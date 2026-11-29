(() => {
  const imagem = document.querySelector('#imagem-questao');
  if (!imagem) return;

  const erro = document.querySelector('#erro-tamanho-imagem');
  const limite = 8 * 1024 * 1024;
  imagem.addEventListener('change', () => {
    const excedeuLimite = imagem.files[0]?.size > limite;
    imagem.setCustomValidity(excedeuLimite ? erro.textContent : '');
    erro.hidden = !excedeuLimite;
  });
})();
