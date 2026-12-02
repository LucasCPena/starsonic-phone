//go:build linux

package mapa

import (
	"io/fs"
	"syscall"
	"time"
)

// ultimoUso é o instante em que a imagem foi usada pela última vez: o atime que o servidor mesmo grava com
// os.Chtimes. Onde o sistema não o diz, vale o mtime.
func ultimoUso(fi fs.FileInfo) time.Time {
	if st, ok := fi.Sys().(*syscall.Stat_t); ok {
		return time.Unix(int64(st.Atim.Sec), int64(st.Atim.Nsec))
	}
	return fi.ModTime()
}
