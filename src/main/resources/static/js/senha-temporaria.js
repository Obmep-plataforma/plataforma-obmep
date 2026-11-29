const senha = document.getElementById('senha-temporaria');
const botaoCopiar = document.getElementById('copiar-senha');
const estadoCopia = document.getElementById('estado-copia');

botaoCopiar.hidden = false;
botaoCopiar.addEventListener('click', async () => {
  estadoCopia.textContent = '';
  try {
    await navigator.clipboard.writeText(senha.textContent);
    estadoCopia.textContent = 'Senha copiada.';
    return;
  } catch {
    // A API de clipboard pode estar indisponível em instalações sem HTTPS.
  }

  const selecao = window.getSelection();
  const intervalo = document.createRange();
  intervalo.selectNodeContents(senha);
  selecao.removeAllRanges();
  selecao.addRange(intervalo);
  try {
    if (document.execCommand('copy')) {
      selecao.removeAllRanges();
      estadoCopia.textContent = 'Senha copiada.';
      return;
    }
  } catch {
    // A senha já está selecionada para a cópia pelo navegador.
  }
  estadoCopia.textContent = 'Senha selecionada. Use o comando de copiar do navegador.';
});
