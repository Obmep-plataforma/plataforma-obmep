(() => {
  const pagina = document.documentElement;
  const chave = 'obmep.aparencia';

  try {
    if (localStorage.getItem(chave) === 'escuro') {
      pagina.dataset.aparencia = 'escuro';
    }
  } catch {
    // O navegador pode bloquear o armazenamento.
  }

  document.addEventListener('DOMContentLoaded', () => {
    const botao = document.querySelector('[data-alternar-aparencia]');
    if (!botao) return;

    const atualizarBotao = () => {
      botao.setAttribute('aria-pressed', String(pagina.dataset.aparencia === 'escuro'));
    };
    atualizarBotao();
    botao.hidden = false;

    botao.addEventListener('click', () => {
      const aparencia = pagina.dataset.aparencia === 'escuro' ? 'claro' : 'escuro';
      pagina.dataset.aparencia = aparencia;
      atualizarBotao();
      try {
        localStorage.setItem(chave, aparencia);
      } catch {
        // A troca continua disponível nesta página.
      }
    });
  });
})();
