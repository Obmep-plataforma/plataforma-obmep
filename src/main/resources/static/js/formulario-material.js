(() => {
  const formato = document.querySelector('#formato-material');
  if (!formato) return;

  const camposLink = document.querySelector('#material-link');
  const camposPdf = document.querySelector('#material-pdf');
  const url = camposLink.querySelector('input');
  const pdf = camposPdf.querySelector('input');
  const limite = 8 * 1024 * 1024;

  function atualizarFormato() {
    const arquivoSelecionado = formato.value === 'ARQUIVO';
    camposLink.hidden = arquivoSelecionado;
    camposPdf.hidden = !arquivoSelecionado;
    url.disabled = arquivoSelecionado;
    url.required = !arquivoSelecionado;
    pdf.disabled = !arquivoSelecionado;
    pdf.required = arquivoSelecionado;
  }

  formato.addEventListener('change', atualizarFormato);
  pdf.addEventListener('change', () => {
    const tamanho = pdf.files[0]?.size ?? 0;
    pdf.setCustomValidity(tamanho > limite ? 'Selecione um PDF de até 8 MiB.' : '');
  });
  atualizarFormato();
})();
