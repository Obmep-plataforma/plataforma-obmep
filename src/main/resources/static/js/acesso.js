document.querySelectorAll('.alternar-senha').forEach((botao) => {
  const campo = document.getElementById(botao.getAttribute('aria-controls'));
  botao.hidden = false;
  botao.addEventListener('click', () => {
    const mostrar = campo.type === 'password';
    campo.type = mostrar ? 'text' : 'password';
    botao.setAttribute('aria-pressed', String(mostrar));
  });
});

const trocaSenha = document.getElementById('troca-senha');
if (trocaSenha) {
  const botaoSalvar = trocaSenha.querySelector('button:not([type])');
  const aviso = document.getElementById('erro-troca-senha');
  const mensagemFalha = 'Não foi possível confirmar a troca de senha. Tente novamente.';

  trocaSenha.addEventListener('submit', async (evento) => {
    evento.preventDefault();
    if (botaoSalvar.disabled) return;

    const dados = new URLSearchParams(new FormData(trocaSenha));
    botaoSalvar.disabled = true;
    aviso.hidden = true;
    aviso.textContent = '';

    try {
      const resposta = await fetch(trocaSenha.action, { method: 'POST', body: dados });
      if (resposta.redirected) {
        trocaSenha.reset();
        window.location.replace(resposta.url);
        return;
      }
      if (!resposta.ok) {
        aviso.textContent = resposta.status === 403
          ? 'Não foi possível continuar nesta sessão. Saia e entre novamente para tentar a troca.'
          : mensagemFalha;
      } else {
        const pagina = new DOMParser().parseFromString(await resposta.text(), 'text/html');
        aviso.textContent = pagina.getElementById(aviso.id)?.textContent.trim() || mensagemFalha;
      }
    } catch {
      aviso.textContent = mensagemFalha;
    } finally {
      botaoSalvar.disabled = false;
      aviso.hidden = !aviso.textContent;
    }
  });
}
