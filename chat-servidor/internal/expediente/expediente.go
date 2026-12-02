// Package expediente tem as regras do expediente de uma empresa: em quais horas de
// cada dia da semana a localização dos motoristas pode ser pedida (spec 4.1). Não
// tem banco, nem HTTP, nem relógio: quem chama diz que horas são.
package expediente

import (
	"errors"
	"fmt"
	"sort"
	"time"
	_ "time/tzdata" // o pacote anda sozinho, sem depender do internal/tempo
)

// Turno é o horário de um dia, em "HH:MM". Um Fim menor que o Inicio passa da
// meia-noite e acaba no dia seguinte, mas o turno é do dia em que começa.
type Turno struct {
	Inicio string `json:"inicio"`
	Fim    string `json:"fim"`
}

// Expediente é o expediente de uma empresa. O índice de Dias é o time.Weekday: 0 é o
// domingo, e nil é "sem expediente".
type Expediente struct {
	Fuso string    `json:"fuso"`
	Dias [7]*Turno `json:"dias"`
}

var fusos = []string{"America/Noronha", "America/Sao_Paulo", "America/Manaus", "America/Rio_Branco"}

// Fusos são os fusos aceitos, nesta ordem.
func Fusos() []string { return append([]string(nil), fusos...) }

// Padrao é o expediente da primeira vez que a empresa liga a localização: de segunda
// a sexta, das 08:00 às 18:00, no horário de Brasília.
func Padrao() Expediente {
	e := Expediente{Fuso: "America/Sao_Paulo"}
	for d := time.Monday; d <= time.Friday; d++ {
		e.Dias[d] = &Turno{Inicio: "08:00", Fim: "18:00"}
	}
	return e
}

// minutos lê "HH:MM" (duas casas em cada parte, de 00:00 a 23:59).
func minutos(s string) (int, error) {
	if len(s) != 5 || s[2] != ':' {
		return 0, fmt.Errorf("horário %q: o formato é HH:MM", s)
	}
	for _, i := range []int{0, 1, 3, 4} {
		if s[i] < '0' || s[i] > '9' {
			return 0, fmt.Errorf("horário %q: o formato é HH:MM", s)
		}
	}
	h := int(s[0]-'0')*10 + int(s[1]-'0')
	m := int(s[3]-'0')*10 + int(s[4]-'0')
	if h > 23 || m > 59 {
		return 0, fmt.Errorf("horário %q: vai de 00:00 a 23:59", s)
	}
	return h*60 + m, nil
}

// Validar diz se o fuso é um dos aceitos e se cada turno tem os horários no formato.
func (e Expediente) Validar() error {
	ok := false
	for _, f := range fusos {
		if e.Fuso == f {
			ok = true
		}
	}
	if !ok {
		return errors.New("fuso fora da lista")
	}
	for _, t := range e.Dias {
		if t == nil {
			continue
		}
		i, err := minutos(t.Inicio)
		if err != nil {
			return err
		}
		f, err := minutos(t.Fim)
		if err != nil {
			return err
		}
		if i == f {
			return errors.New("o turno não pode acabar na hora em que começa")
		}
	}
	return nil
}

type intervalo struct{ de, ate time.Time }

// Agora diz se t cai dentro do expediente e quando isso muda: muda é o próximo
// instante, depois de t, em que dentro troca, e é zero quando nenhum dia tem
// expediente. Um fuso que não carrega dá (false, zero); o Validar já o recusa.
func (e Expediente) Agora(t time.Time) (dentro bool, muda time.Time) {
	loc, err := time.LoadLocation(e.Fuso)
	if err != nil {
		return false, time.Time{}
	}
	t = t.In(loc)

	// Os turnos de ontem (que podem passar da meia-noite) e dos próximos 8 dias.
	var turnos []intervalo
	for d := -1; d <= 8; d++ {
		dia := time.Date(t.Year(), t.Month(), t.Day()+d, 0, 0, 0, 0, loc)
		turno := e.Dias[dia.Weekday()]
		if turno == nil {
			continue
		}
		i, err1 := minutos(turno.Inicio)
		f, err2 := minutos(turno.Fim)
		if err1 != nil || err2 != nil || i == f {
			continue
		}
		fim := time.Date(dia.Year(), dia.Month(), dia.Day(), f/60, f%60, 0, 0, loc)
		if f < i {
			fim = fim.AddDate(0, 0, 1)
		}
		turnos = append(turnos, intervalo{
			de:  time.Date(dia.Year(), dia.Month(), dia.Day(), i/60, i%60, 0, 0, loc),
			ate: fim,
		})
	}

	estaDentro := func(x time.Time) bool {
		for _, v := range turnos {
			if !x.Before(v.de) && x.Before(v.ate) {
				return true
			}
		}
		return false
	}

	var bordas []time.Time
	for _, v := range turnos {
		for _, b := range []time.Time{v.de, v.ate} {
			if b.After(t) {
				bordas = append(bordas, b)
			}
		}
	}
	sort.Slice(bordas, func(i, j int) bool { return bordas[i].Before(bordas[j]) })

	dentro = estaDentro(t)
	for _, b := range bordas {
		if estaDentro(b) != dentro {
			return dentro, b
		}
	}
	return dentro, time.Time{}
}
