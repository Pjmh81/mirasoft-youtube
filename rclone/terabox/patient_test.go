package terabox

import (
	"bytes"
	"context"
	"crypto/md5"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/rclone/rclone/lib/rest"
)

// Servidor TeraBox simulado: corta la conexión y la app cierra la compuerta, como al perder el Wi-Fi.
func TestSubidaSobreviveACortes(t *testing.T) {
	msbPoll, msbDelay, msbMax = 10*time.Millisecond, 20*time.Millisecond, 50*time.Millisecond
	gate := filepath.Join(t.TempDir(), "gate")
	t.Setenv("MSB_GATE", gate)
	data := bytes.Repeat([]byte("0123456789abcdef"), (4<<20)*3/16+1000)
	var mu sync.Mutex
	parts := map[int][]byte{}
	calls := map[int]int{}
	duringGate, creates, precreates := 0, 0, 0
	var firstPartAt, restSentAt time.Time
	srv := httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		mu.Lock()
		defer mu.Unlock()
		if _, err := os.Stat(gate); err == nil {
			duringGate++
		}
		switch {
		case strings.HasPrefix(r.URL.Path, "/api/precreate"):
			precreates++
			_, _ = io.WriteString(w, `{"errno":0,"uploadid":"U1","return_type":1}`)
		case strings.Contains(r.URL.Path, "superfile2"):
			n, _ := strconv.Atoi(r.URL.Query().Get("partseq"))
			calls[n]++
			if n == 1 && calls[n] <= 6 { // un corte largo: más intentos que los 4 originales
				if calls[n] == 2 {
					_ = os.WriteFile(gate, nil, 0600)
					go func() { time.Sleep(300 * time.Millisecond); _ = os.Remove(gate) }()
				}
				c, _, _ := w.(http.Hijacker).Hijack()
				_ = c.Close()
				return
			}
			file, _, err := r.FormFile("file")
			if err != nil {
				t.Error(err)
				return
			}
			b, _ := io.ReadAll(file)
			parts[n] = b
			if n == 0 {
				firstPartAt = time.Now()
			}
			_, _ = fmt.Fprintf(w, `{"md5":"%x","partseq":%d}`, md5.Sum(b), n)
		case strings.HasPrefix(r.URL.Path, "/api/create"):
			creates++
			var list []string
			_ = json.Unmarshal([]byte(r.FormValue("block_list")), &list)
			j, _ := json.Marshal(list)
			_, _ = fmt.Fprintf(w, `{"errno":0,"md5":"%s","size":%d}`, codificar(fmt.Sprintf("%x", md5.Sum(j))), len(data))
		default:
			t.Error("petición inesperada", r.URL.Path)
		}
	}))
	defer srv.Close()
	newFs := func() *Fs {
		f := &Fs{name: "t", opt: &Options{UploadThreads: 2}, baseURL: srv.URL, jsToken: "x", uploadHost: strings.TrimPrefix(srv.URL, "https://")}
		f.client = rest.NewClient(srv.Client()) // confía solo en el certificado del servidor de prueba
		f.uploadHostMX.Do(func() {})
		f.isPremiumMX.Do(func() {})
		return f
	}

	t.Setenv("MSB_PATIENT", "")
	if err := newFs().apiFileUpload(context.Background(), "/a", int64(len(data)), time.Now(), bytes.NewReader(data), nil, 3); err == nil {
		t.Fatal("sin paciencia el corte debía hacer fallar la subida")
	}

	mu.Lock()
	parts, calls, creates, precreates, duringGate = map[int][]byte{}, map[int]int{}, 0, 0, 0
	mu.Unlock()
	t.Setenv("MSB_PATIENT", "1m")
	// La entrada llega despacio: el primer trozo debe subir antes de tener el archivo entero.
	pr, pw := io.Pipe()
	go func() {
		_, _ = pw.Write(data[:5<<20])
		for i := 0; i < 500; i++ {
			mu.Lock()
			ready := len(parts) > 0
			mu.Unlock()
			if ready {
				break
			}
			time.Sleep(10 * time.Millisecond)
		}
		restSentAt = time.Now()
		_, _ = pw.Write(data[5<<20:])
		_ = pw.Close()
	}()
	if err := newFs().apiFileUpload(context.Background(), "/a", int64(len(data)), time.Now(), pr, nil, 3); err != nil {
		t.Fatal(err)
	}
	var all []byte
	for i := 0; i < len(parts); i++ {
		all = append(all, parts[i]...)
	}
	if !bytes.Equal(all, data) {
		t.Fatal("lo subido no coincide")
	}
	if precreates != 1 || creates != 1 || calls[0] != 1 || calls[1] != 7 {
		t.Fatalf("se repitió de más: precreate %d create %d trozos %v", precreates, creates, calls)
	}
	if duringGate > 1 { // como mucho la petición que ya estaba saliendo
		t.Fatalf("se enviaron %d peticiones con la compuerta cerrada", duringGate)
	}
	if !firstPartAt.Before(restSentAt) {
		t.Fatal("el primer trozo no subió antes de recibir el resto")
	}
}

// codificar es la inversa de decodeMD5: así responde TeraBox.
func codificar(sum string) string {
	n := sum[8:16] + sum[0:8] + sum[24:32] + sum[16:24]
	o := make([]byte, 32)
	for i := range o {
		v, _ := strconv.ParseInt(string(n[i]), 16, 8)
		o[i] = fmt.Sprintf("%x", int(v)^(i&15))[0]
	}
	v, _ := strconv.ParseInt(string(o[9]), 16, 8)
	o[9] = byte('g' + v)
	return string(o)
}
