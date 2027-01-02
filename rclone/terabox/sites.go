// Varias cuentas de TeraBox a la vez (MiraSoft Drive).

package terabox

import (
	"net/url"
	"slices"
	"strings"
	"time"
)

var (
	msbSiteWait = 700 * time.Millisecond
	msbSites    = []string{"https://www.terabox.com", "https://www.1024terabox.com", "https://www.terabox.app", "https://www.1024tera.com"}
)

// msbSiteList son las direcciones donde puede vivir esta cuenta: la suya otra vez, la elegida al conectar y las demás de TeraBox.
func (f *Fs) msbSiteList() []string {
	l := []string{f.baseURL}
	add := func(s string) {
		if s = strings.TrimSuffix(s, "/"); !slices.Contains(l, s) {
			l = append(l, s)
		}
	}
	add(f.opt.Domain)
	// Con un servidor propio (pruebas) no se sale a internet.
	if u, err := url.Parse(f.opt.Domain); err == nil && slices.ContainsFunc(msbSites, func(s string) bool {
		h := strings.TrimPrefix(s, "https://www.")
		return u.Host == h || strings.HasSuffix(u.Host, "."+h)
	}) {
		for _, s := range msbSites {
			add(s)
		}
	}
	return l
}

func (f *Fs) msbNextSite(n int) string {
	if l := f.msbSiteList(); n < len(l) {
		return l[n]
	}
	return ""
}

// msbKeepSite recuerda la dirección que sí respondió.
func (f *Fs) msbKeepSite(n int) {
	l := f.msbSiteList()
	if n < 1 || n > len(l) || l[n-1] == f.baseURL {
		return
	}
	f.baseURL = l[n-1]
	if err := ConfigSet(f.name, "baseURL", f.baseURL); err != nil {
		debug(f.opt, 1, "Can't save new baseURL %s to config, %s", f.baseURL, err)
	}
}
