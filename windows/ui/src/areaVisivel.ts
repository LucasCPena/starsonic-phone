// (iPhone 1.0) A área visível do iPhone (o window.visualViewport): com o teclado aberto, a parte da tela acima dele. A
// janela do modo iPhone (o .win, no app.css) fica com a altura dela e no lugar dela (o offsetTop: o iPhone rola a área
// visível para mostrar o campo), e o campo de escrever do chat fica logo acima do teclado. Com o teclado (a área visível
// mais de 100 px menor que a janela), o <html> leva o data-teclado: embaixo, a janela fica sem a área segura da barra
// de voltar ao início, que o teclado cobre. As medidas ficam no style do <html>: o --altura-visivel e o --topo-visivel.

/** A área visível mais de 100 px menor que a janela é o teclado. */
const TECLADO_PX = 100;

/**
 * Acompanha a área visível: as medidas agora e a cada `resize` e `scroll` dela (lidas do window.visualViewport na hora
 * de cada evento). Devolve o parar, que tira as medidas e o data-teclado. Sem o visualViewport, nada muda: a janela
 * fica com a tela toda.
 */
export function acompanharAAreaVisivel(): () => void {
  const area = window.visualViewport;
  if (!area) return () => {};
  const raiz = document.documentElement;
  const medir = () => {
    const agora = window.visualViewport ?? area;
    raiz.style.setProperty('--altura-visivel', `${agora.height}px`);
    raiz.style.setProperty('--topo-visivel', `${agora.offsetTop}px`);
    raiz.toggleAttribute('data-teclado', window.innerHeight - agora.height > TECLADO_PX);
  };
  medir();
  area.addEventListener('resize', medir);
  area.addEventListener('scroll', medir);
  return () => {
    area.removeEventListener('resize', medir);
    area.removeEventListener('scroll', medir);
    raiz.style.removeProperty('--altura-visivel');
    raiz.style.removeProperty('--topo-visivel');
    raiz.removeAttribute('data-teclado');
  };
}
