/// A ponte da página (spec do iPhone, 6.1): um objeto com a forma do `window.chrome.webview` do WebView2 (o
/// `postMessage` e o evento `message`), para o `bridge.ts` da windows/ui não mudar. Roda no começo do documento, só no
/// quadro principal. A página manda cada comando como texto JSON ao tratador `starsonic`; o hospedeiro entrega cada
/// mensagem como texto pelo `__starsonicRecebe` (o `event.data` é o texto, como o do WebView2 com o
/// PostWebMessageAsJson lido pelo bridge.ts). O `starsonicPronto` avisa quando a página põe o `body[data-pronto]`.
enum BridgeScript {
    static let messageHandler = "starsonic"
    static let readyHandler = "starsonicPronto"
    static let source = """
    (() => {
      const ouvintes = new Set();
      window.chrome = window.chrome || {};
      window.chrome.webview = {
        postMessage(mensagem) { window.webkit.messageHandlers.starsonic.postMessage(JSON.stringify(mensagem)); },
        addEventListener(tipo, ouvinte) { if (tipo === 'message') ouvintes.add(ouvinte); },
        removeEventListener(tipo, ouvinte) { if (tipo === 'message') ouvintes.delete(ouvinte); },
      };
      window.__starsonicRecebe = (texto) => {
        for (const ouvinte of [...ouvintes]) {
          try { ouvinte({ data: texto }); } catch (erro) { console.error(erro); }
        }
      };
      const vigiarOPronto = () => {
        const avisar = () => {
          if (!document.body.hasAttribute('data-pronto')) return false;
          window.webkit.messageHandlers.starsonicPronto.postMessage(true);
          return true;
        };
        if (avisar()) return;
        const vigia = new MutationObserver(() => { if (avisar()) vigia.disconnect(); });
        vigia.observe(document.body, { attributes: true, attributeFilter: ['data-pronto'] });
      };
      if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', vigiarOPronto, { once: true });
      else vigiarOPronto();
    })();
    """
}
