package localizacao

// DepoisDeLer põe f para rodar no AvisarMotorista entre a leitura do estado e a entrega do aviso ao hub. Chame antes
// de qualquer aviso do teste.
func (s *Servico) DepoisDeLer(f func()) { s.depoisDeLer = f }
