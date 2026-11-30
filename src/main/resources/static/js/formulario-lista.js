(() => {
  const formulario = document.querySelector("[data-editor-lista]");
  if (!formulario) return;

  const busca = formulario.querySelector("[data-busca]");
  const acervo = formulario.querySelector("[data-acervo]");
  const adicionar = formulario.querySelector("[data-adicionar]");
  const ver = formulario.querySelector("[data-ver]");
  const resumo = formulario.querySelector("[data-resumo]");
  const ordem = formulario.querySelector("[data-ordem]");
  const modelo = formulario.querySelector("[data-item]");
  const vazio = formulario.querySelector("[data-vazio]");
  const semResultados = formulario.querySelector("[data-sem-resultados]");
  const feedback = formulario.querySelector("[data-feedback]");
  const publicar = formulario.querySelector("[data-publicar]");

  const normalizar = texto => texto.normalize("NFD").replace(/\p{Diacritic}/gu, "").toLowerCase();
  const opcoes = [...acervo.options].map(opcao => ({
    opcao,
    busca: normalizar(opcao.dataset.rotulo)
  }));
  const porId = new Map(opcoes.map(({ opcao }) => [opcao.value, opcao]));

  function atualizarAcoesAcervo() {
    const opcao = acervo.selectedOptions[0];
    adicionar.disabled = !opcao;
    ver.hidden = !opcao;
    resumo.textContent = opcao?.dataset.rotulo ?? "";
    if (opcao) ver.href = opcao.dataset.detalhe;
  }

  function filtrarAcervo() {
    const selecionada = acervo.value;
    const incluidas = new Set([...ordem.querySelectorAll("input")].map(input => input.value));
    const termos = normalizar(busca.value).trim().split(/\s+/);
    const disponiveis = opcoes
      .filter(({ opcao, busca }) => !incluidas.has(opcao.value) && termos.every(termo => busca.includes(termo)))
      .map(({ opcao }) => opcao);
    acervo.replaceChildren(...disponiveis);
    acervo.value = selecionada;
    semResultados.hidden = disponiveis.length > 0;
    atualizarAcoesAcervo();
  }

  function incluir(opcao) {
    const item = modelo.content.firstElementChild.cloneNode(true);
    item.querySelector("input").value = opcao.value;
    item.querySelector("[data-rotulo]").textContent = opcao.dataset.rotulo;
    for (const botao of item.querySelectorAll("button")) {
      botao.setAttribute("aria-label", botao.textContent + ": " + opcao.dataset.rotulo);
    }
    ordem.append(item);
  }

  function atualizarOrdem(mensagem = "") {
    const itens = [...ordem.children];
    itens.forEach((item, indice) => {
      item.querySelector('[data-acao="subir"]').disabled = indice === 0;
      item.querySelector('[data-acao="descer"]').disabled = indice === itens.length - 1;
    });
    vazio.hidden = itens.length > 0;
    publicar.disabled = itens.length === 0;
    feedback.textContent = mensagem;
  }

  const preSelecao = new Set([...formulario.querySelectorAll("[data-preselecao] input")].map(input => input.value));
  for (const id of preSelecao) {
    const opcao = porId.get(id);
    if (opcao) incluir(opcao);
  }
  filtrarAcervo();
  atualizarOrdem();

  busca.addEventListener("input", filtrarAcervo);
  busca.addEventListener("keydown", evento => {
    if (evento.key === "Enter") evento.preventDefault();
  });
  acervo.addEventListener("change", atualizarAcoesAcervo);
  acervo.addEventListener("keydown", evento => {
    if (evento.key === "Enter") {
      evento.preventDefault();
      adicionar.click();
    }
  });
  adicionar.addEventListener("click", () => {
    const opcao = acervo.selectedOptions[0];
    if (!opcao) return;
    incluir(opcao);
    filtrarAcervo();
    atualizarOrdem("Questão adicionada à posição " + ordem.children.length + ".");
    acervo.focus();
  });

  ordem.addEventListener("click", evento => {
    const botao = evento.target.closest("button[data-acao]");
    if (!botao) return;
    const item = botao.closest("li");
    if (botao.dataset.acao === "remover") {
      const proximo = item.nextElementSibling ?? item.previousElementSibling;
      item.remove();
      filtrarAcervo();
      atualizarOrdem("Questão removida.");
      (proximo?.querySelector('[data-acao="remover"]') ?? acervo).focus();
      return;
    }
    if (botao.dataset.acao === "subir") {
      item.previousElementSibling.before(item);
    } else {
      item.nextElementSibling.after(item);
    }
    const posicao = [...ordem.children].indexOf(item) + 1;
    atualizarOrdem("Questão movida para a posição " + posicao + ".");
    (botao.disabled ? item.querySelector('[data-acao="remover"]') : botao).focus();
  });

  formulario.addEventListener("submit", () => { publicar.disabled = true; });
  window.addEventListener("pageshow", () => { publicar.disabled = ordem.children.length === 0; });
})();
