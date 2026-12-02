// As marcas da página de uma empresa ("Manda a localização" e "Mostra o mapa"): cada caixa manda o formulário dela
// sozinha, ao mudar. Sem este script, o botão "Guardar" ao lado de cada caixa faz o mesmo. O ouvinte fica no
// documento, e não em cada caixa: a atualização sozinha (atualizar.js) troca a tabela das pessoas por uma nova, e
// as caixas novas já valem. O arquivo é externo, e não um script dentro da página, para a CSP default-src 'self'
// valer sem exceção.
(function () {
  "use strict";
  // Com o script, o botão "Guardar" não faz falta: o estilo o esconde.
  document.documentElement.classList.add("com-marcas");
  document.addEventListener("change", function (e) {
    var caixa = e.target;
    if (!caixa || !caixa.hasAttribute || !caixa.hasAttribute("data-envia-ao-mudar") || !caixa.form) {
      return;
    }
    if (caixa.form.requestSubmit) {
      caixa.form.requestSubmit();
    } else {
      caixa.form.submit();
    }
  });
})();
