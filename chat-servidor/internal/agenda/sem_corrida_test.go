//go:build !race

package agenda

// comCorrida diz se os testes rodam com o -race (aqui, não; corrida_test.go é o par dele).
const comCorrida = false
