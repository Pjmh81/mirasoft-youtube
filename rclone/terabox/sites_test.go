package terabox

import (
	"context"
	"io"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"

	"github.com/rclone/rclone/backend/terabox/api"
	"github.com/rclone/rclone/lib/rest"
)

func msbTestFs(base, domain string, c *http.Client) *Fs {
	f := &Fs{name: "t", opt: &Options{Domain: domain, Cookie: "ndus=x"}, baseURL: base}
	f.client = rest.NewClient(c)
	return f
}

// Un "-6" de paso, o una dirección guardada que ya no vale, no deben dar la cuenta por perdida.
func TestVariosSitios(t *testing.T) {
	msbSiteWait = 5 * time.Millisecond
	bad, n := 0, 0
	old := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) { bad++; _, _ = io.WriteString(w, `{"errno":-6}`) }))
	defer old.Close()
	good := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) { n++; _, _ = io.WriteString(w, `{"errno":0}`) }))
	defer good.Close()
	f := msbTestFs(old.URL, good.URL, http.DefaultClient)
	if err := f.apiCheckLogin(context.Background()); err != nil || f.baseURL != good.URL {
		t.Fatalf("no encontró el sitio bueno: %v %s", err, f.baseURL)
	}
	was := bad
	if err := f.apiCheckLogin(context.Background()); err != nil || bad != was {
		t.Fatal("no recordó el sitio bueno")
	}
	f = msbTestFs(old.URL, old.URL, http.DefaultClient)
	if err := f.apiCheckLogin(context.Background()); !api.ErrIsNum(err, -6) {
		t.Fatalf("una sesión cerrada debe dar -6: %v", err)
	}
	k := 0
	flaky := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		if k++; k == 1 {
			_, _ = io.WriteString(w, `{"errno":-6}`)
			return
		}
		_, _ = io.WriteString(w, `{"errno":0}`)
	}))
	defer flaky.Close()
	if err := msbTestFs(flaky.URL, flaky.URL, http.DefaultClient).apiCheckLogin(context.Background()); err != nil {
		t.Fatalf("un rechazo de paso no debe fallar: %v", err)
	}
}
