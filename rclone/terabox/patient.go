// Subidas que sobreviven a los cortes (MiraSoft Box).
//
// MSB_PATIENT: cuánto insistir (p. ej. "20m") ante fallos de red con la red permitida.
// MSB_GATE: mientras exista ese archivo no se envía nada; la app lo crea al perder el Wi-Fi.

package terabox

import (
	"context"
	"errors"
	"io"
	"net"
	"net/url"
	"os"
	"strings"
	"time"

	"github.com/rclone/rclone/fs"
	"github.com/rclone/rclone/fs/fserrors"
)

var (
	msbPoll  = time.Second     // cada cuánto se mira la compuerta
	msbDelay = 2 * time.Second // primera espera entre intentos; da tiempo a que se cierre la compuerta
	msbMax   = 20 * time.Second
)

func msbGated() bool {
	p := os.Getenv("MSB_GATE")
	if p == "" {
		return false
	}
	_, err := os.Stat(p)
	return err == nil
}

func msbWait(ctx context.Context) error {
	for msbGated() {
		select {
		case <-ctx.Done():
			return ctx.Err()
		case <-time.After(msbPoll):
		}
	}
	return ctx.Err()
}

// temporary says whether an error comes from the network or an overloaded server
func msbTemporary(err error) bool {
	var netErr net.Error
	var urlErr *url.Error
	if errors.As(err, &netErr) || errors.As(err, &urlErr) || errors.Is(err, io.ErrUnexpectedEOF) || errors.Is(err, io.EOF) || fserrors.ShouldRetry(err) {
		return true
	}
	m := err.Error()
	return strings.Contains(m, "http error 5") || strings.Contains(m, "http error 429")
}

// msbPatient repeats fn while it fails for temporary reasons. Time spent with the gate closed does not count.
func msbPatient(ctx context.Context, what string, fn func() error) error {
	patience, _ := time.ParseDuration(os.Getenv("MSB_PATIENT"))
	var failing time.Duration
	delay := msbDelay
	for {
		if err := msbWait(ctx); err != nil {
			return err
		}
		start := time.Now()
		err := fn()
		if err == nil || patience <= 0 || ctx.Err() != nil {
			return err
		}
		gated := msbGated()
		if !gated && !msbTemporary(err) {
			return err
		}
		if gated {
			failing, delay = 0, msbDelay
		} else {
			failing += time.Since(start) + delay
			if failing > patience {
				return err
			}
		}
		fs.Logf(nil, "MSB: %s interrumpido, se reintenta: %v", what, err)
		select {
		case <-ctx.Done():
			return ctx.Err()
		case <-time.After(delay):
		}
		if delay *= 2; delay > msbMax {
			delay = msbMax
		}
	}
}
