//go:build race

package admin_test

// comCorrida diz se os testes rodam com o -race, que deixa o código bem mais lento: os limites de tempo dos testes
// crescem com ele.
const comCorrida = true
