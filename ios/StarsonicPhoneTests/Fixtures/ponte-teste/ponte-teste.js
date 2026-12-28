// A página de teste da ponte (BridgeTests), sem CSP: o que os testes leem fica no window.
// Logo no começo: a ponte já existe antes dos scripts da página (o script do hospedeiro roda no começo do documento).
window.__tipoDoShim = typeof window.chrome?.webview?.postMessage;
window.__recebidas = [];
window.__chamadasDoBuffer = 0;

const ponte = window.chrome.webview;

// Cada mensagem: o tipo do event.data e o texto, o pronto numa mensagem `state`, e o eco ao hospedeiro.
ponte.addEventListener('message', (evento) => {
  const texto = evento.data;
  window.__recebidas.push({ tipo: typeof texto, texto });
  try {
    if (JSON.parse(texto).type === 'state') document.body.dataset.pronto = '';
  } catch (erro) {
    // Um texto que não é JSON só fica guardado.
  }
  ponte.postMessage({ v: 1, cmd: 'eco', recebido: texto });
});

// O sharedbufferreceived (o vídeo do Windows) nunca chega no iPhone: um ouvinte que fica e outro que sai, os dois
// contando e lançando.
const doBuffer = () => {
  window.__chamadasDoBuffer += 1;
  throw new Error('o sharedbufferreceived não existe no iPhone');
};
const doBufferQueSai = () => {
  window.__chamadasDoBuffer += 1;
  throw new Error('o ouvinte tirado rodou');
};
ponte.addEventListener('sharedbufferreceived', doBuffer);
ponte.addEventListener('sharedbufferreceived', doBufferQueSai);
ponte.removeEventListener('sharedbufferreceived', doBufferQueSai);

ponte.postMessage({ v: 1, cmd: 'ready' });
