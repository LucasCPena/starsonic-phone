//go:build !linux

package mapa

import (
	"io/fs"
	"time"
)

// ultimoUso fora do Linux: o atime não se lê do mesmo jeito, então o último uso é o mtime (a validade). O servidor
// roda no Linux; isto só deixa o pacote compilar nos outros sistemas.
func ultimoUso(fi fs.FileInfo) time.Time { return fi.ModTime() }
