// A vista do mapa para as telas: a de agora, e de novo a cada mudança do cliente (como o usarReunioes.ts).
import { useLayoutEffect, useState } from 'preact/hooks';
import type { MapaCliente } from './cliente';
import type { VistaMapa } from './tipos';

export function useVistaMapa(cliente: MapaCliente): VistaMapa {
  const [vista, setVista] = useState(() => cliente.vista());
  useLayoutEffect(() => {
    const parar = cliente.assinar(() => setVista(cliente.vista()));
    // O que mudou entre o primeiro desenho e a assinatura.
    setVista(cliente.vista());
    return parar;
  }, [cliente]);
  return vista;
}
