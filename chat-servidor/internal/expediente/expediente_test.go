package expediente

import (
	"encoding/json"
	"reflect"
	"testing"
	"time"
)

func local(t *testing.T, fuso string, a, m, d, h, min int) time.Time {
	t.Helper()
	loc, err := time.LoadLocation(fuso)
	if err != nil {
		t.Fatal(err)
	}
	return time.Date(a, time.Month(m), d, h, min, 0, 0, loc)
}

func TestExpediente_Padrao(t *testing.T) {
	e := Padrao()
	if e.Fuso != "America/Sao_Paulo" {
		t.Errorf("Fuso = %q; quer America/Sao_Paulo", e.Fuso)
	}
	for d, turno := range e.Dias {
		seg := d >= 1 && d <= 5
		if !seg {
			if turno != nil {
				t.Errorf("dia %d deveria ser sem expediente", d)
			}
			continue
		}
		if turno == nil || turno.Inicio != "08:00" || turno.Fim != "18:00" {
			t.Errorf("dia %d = %+v; quer 08:00–18:00", d, turno)
		}
	}
	if err := e.Validar(); err != nil {
		t.Errorf("Validar() = %v; o padrão é válido", err)
	}
}

func TestExpediente_Fusos(t *testing.T) {
	quer := []string{"America/Noronha", "America/Sao_Paulo", "America/Manaus", "America/Rio_Branco"}
	if got := Fusos(); !reflect.DeepEqual(got, quer) {
		t.Errorf("Fusos() = %v; quer %v", got, quer)
	}
}

func TestExpediente_DentroEFora(t *testing.T) {
	const sp = "America/Sao_Paulo"
	// 2026-11-30 é uma segunda-feira.
	for _, c := range []struct {
		nome   string
		agora  time.Time
		dentro bool
		muda   time.Time
	}{
		{"seg 07:59", local(t, sp, 2026, 11, 30, 7, 59), false, local(t, sp, 2026, 11, 30, 8, 0)},
		{"seg 08:00", local(t, sp, 2026, 11, 30, 8, 0), true, local(t, sp, 2026, 11, 30, 18, 0)},
		{"seg 17:59", local(t, sp, 2026, 11, 30, 17, 59), true, local(t, sp, 2026, 11, 30, 18, 0)},
		{"seg 18:00", local(t, sp, 2026, 11, 30, 18, 0), false, local(t, sp, 2026, 12, 1, 8, 0)},
		{"sex 18:00", local(t, sp, 2026, 12, 4, 18, 0), false, local(t, sp, 2026, 12, 7, 8, 0)},
		{"sáb 12:00", local(t, sp, 2026, 12, 5, 12, 0), false, local(t, sp, 2026, 12, 7, 8, 0)},
	} {
		dentro, muda := Padrao().Agora(c.agora.UTC())
		if dentro != c.dentro || !muda.Equal(c.muda) {
			t.Errorf("%s: Agora = (%v, %v); quer (%v, %v)", c.nome, dentro, muda, c.dentro, c.muda)
		}
	}
}

func TestExpediente_VirandoAMeiaNoite(t *testing.T) {
	const mn = "America/Manaus"
	e := Expediente{Fuso: mn}
	e.Dias[1] = &Turno{Inicio: "22:00", Fim: "06:00"}
	if err := e.Validar(); err != nil {
		t.Fatal(err)
	}
	// 2026-11-30 é segunda; 2026-12-07 é a segunda seguinte.
	for _, c := range []struct {
		nome   string
		agora  time.Time
		dentro bool
		muda   time.Time
	}{
		{"seg 23:00", local(t, mn, 2026, 11, 30, 23, 0), true, local(t, mn, 2026, 12, 1, 6, 0)},
		{"ter 05:59", local(t, mn, 2026, 12, 1, 5, 59), true, local(t, mn, 2026, 12, 1, 6, 0)},
		{"ter 06:00", local(t, mn, 2026, 12, 1, 6, 0), false, local(t, mn, 2026, 12, 7, 22, 0)},
		{"seg 21:59", local(t, mn, 2026, 11, 30, 21, 59), false, local(t, mn, 2026, 11, 30, 22, 0)},
	} {
		dentro, muda := e.Agora(c.agora.UTC())
		if dentro != c.dentro || !muda.Equal(c.muda) {
			t.Errorf("%s: Agora = (%v, %v); quer (%v, %v)", c.nome, dentro, muda, c.dentro, c.muda)
		}
	}
}

func TestExpediente_TurnosEmSequencia(t *testing.T) {
	const sp = "America/Sao_Paulo"
	// O turno da segunda vira a noite e o da terça começa na hora em que ele acaba.
	e := Expediente{Fuso: sp}
	e.Dias[1] = &Turno{Inicio: "22:00", Fim: "06:00"}
	e.Dias[2] = &Turno{Inicio: "06:00", Fim: "12:00"}
	dentro, muda := e.Agora(local(t, sp, 2026, 11, 30, 23, 0))
	if !dentro || !muda.Equal(local(t, sp, 2026, 12, 1, 12, 0)) {
		t.Errorf("Agora = (%v, %v); quer (true, ter 12:00)", dentro, muda)
	}
}

func TestExpediente_SemDia(t *testing.T) {
	e := Expediente{Fuso: "America/Sao_Paulo"}
	dentro, muda := e.Agora(local(t, "America/Sao_Paulo", 2026, 11, 30, 10, 0))
	if dentro || !muda.IsZero() {
		t.Errorf("Agora = (%v, %v); quer (false, zero)", dentro, muda)
	}
}

func TestExpediente_Invalido(t *testing.T) {
	com := func(f func(*Expediente)) Expediente {
		e := Padrao()
		f(&e)
		return e
	}
	for nome, e := range map[string]Expediente{
		"fuso fora da lista":  com(func(e *Expediente) { e.Fuso = "Europe/Lisbon" }),
		"fuso vazio":          com(func(e *Expediente) { e.Fuso = "" }),
		"24:00":               com(func(e *Expediente) { e.Dias[1].Fim = "24:00" }),
		"8:00":                com(func(e *Expediente) { e.Dias[1].Inicio = "8:00" }),
		"08:60":               com(func(e *Expediente) { e.Dias[1].Fim = "08:60" }),
		"08h00":               com(func(e *Expediente) { e.Dias[1].Inicio = "08h00" }),
		"início igual ao fim": com(func(e *Expediente) { e.Dias[1] = &Turno{Inicio: "09:00", Fim: "09:00"} }),
	} {
		if e.Validar() == nil {
			t.Errorf("%s: Validar() = nil; quer erro", nome)
		}
	}
}

func TestExpediente_JSON(t *testing.T) {
	const texto = `{"fuso":"America/Sao_Paulo","dias":[null,{"inicio":"08:00","fim":"18:00"},null,null,null,null,null]}`
	var e Expediente
	if err := json.Unmarshal([]byte(texto), &e); err != nil {
		t.Fatal(err)
	}
	if e.Fuso != "America/Sao_Paulo" || e.Dias[0] != nil || e.Dias[1] == nil ||
		e.Dias[1].Inicio != "08:00" || e.Dias[1].Fim != "18:00" {
		t.Fatalf("lido = %+v", e)
	}
	saiu, err := json.Marshal(e)
	if err != nil {
		t.Fatal(err)
	}
	if string(saiu) != texto {
		t.Errorf("saiu %s; quer %s", saiu, texto)
	}
}
