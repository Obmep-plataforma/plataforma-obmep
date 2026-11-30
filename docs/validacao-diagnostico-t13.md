# T13 — Diagnóstico inicial por edição

A entrega implementa o diagnóstico inicial do aluno usando a participação na
edição como limite do histórico. A modelagem já existente no banco foi tratada
como referência nos pontos em que o documento de projeto diverge dela.

## Decisões de comportamento

- Cada tema ativo pode ter uma questão de amostra ativa escolhida entre as
  questões associadas ao próprio tema. Apenas temas com amostra configurada
  entram no diagnóstico. A configuração do acervo é compartilhada pelas
  edições.
- O aluno responde exatamente uma de três opções: **Domino este tema**,
  **Preciso revisar** ou **Ainda não estudei**.
- **Pular por enquanto** não grava uma resposta. O tema continua pendente e o
  diagnóstico só pode ser concluído depois que todos os temas forem respondidos.
- O diagnóstico pertence à participação do aluno. Uma nova edição abre um novo
  diagnóstico e mantém separado o resultado das edições anteriores.
- Enquanto o diagnóstico estiver aberto, novos temas elegíveis da mesma edição
  são incluídos sem duplicar os itens já existentes. Os itens guardam uma
  referência da amostra usada no momento da avaliação.

## Jornada entregue

- Professor e monitor abrem **Diagnóstico** no menu para consultar quais temas
  entram na avaliação. Para cada tema, podem cadastrar uma questão no acervo
  com o tema já selecionado, escolher a amostra e salvar o vínculo.
- No primeiro acesso com diagnóstico pendente, a página inicial direciona o
  aluno para `/estudo/diagnostico`.
- **Continuar depois** abre o painel sem apagar ou concluir o diagnóstico.
- A tela mostra progresso, navegação entre temas, imagem protegida da questão de
  amostra, as três respostas e a ação de pular.
- Após a conclusão, o resultado e o painel apresentam recomendações na ordem:
  temas ainda não estudados, temas para revisão e temas dominados.
- A imagem da amostra só é servida quando ela pertence a um item do diagnóstico
  da participação atual do aluno.
- A edição de tema permite configurar ou retirar a questão de amostra.
- Uma amostra retirada do acervo aparece como indisponível na configuração.
  A equipe pode substituí-la para os próximos diagnósticos. Os itens já
  apresentados continuam ligados à versão que o aluno recebeu.

## Banco de dados

A `main` aplica `V11.1__criar_diagnostico.sql` após a V11 de materiais. A
migração do diagnóstico faz três alterações no esquema.

- associa a amostra ao tema e garante que a questão escolhida está vinculada ao
  mesmo tema;
- cria um diagnóstico por participação, com no máximo um diagnóstico aberto;
- cria os itens com tema e questão de amostra, aceitando somente as três
  respostas definidas e mantendo a resposta nula enquanto o tema estiver
  pendente.

A V12 converte `REVISAO` em `EM_ESTUDO` para alinhar as respostas ao dicionário
de dados. Ela registra o uso das versões de questão em diagnósticos existentes.
Novas avaliações registram esse uso ao incluir a amostra, na mesma transação.

## Validação em 29/11/2026

- Na validação isolada da T13, `./mvnw verify` foi executado contra PostgreSQL
  18.7. Naquela revisão, a migração do diagnóstico ainda usava a versão V11.
  O resultado foi **207 testes, zero falhas, erros ou testes pulados**, JAR
  gerado e `BUILD SUCCESS`.
- Os testes específicos cobrem abertura e reaproveitamento por participação,
  inclusão de novos temas elegíveis, as três respostas, tema pulado, bloqueio da
  conclusão incompleta, ordenação das recomendações, isolamento por edição,
  redirecionamento inicial, painel, resultado e autorização das imagens.
- No navegador, um aluno temporário percorreu os três tipos de resposta,
  concluiu o diagnóstico e conferiu o resultado e o resumo no painel.
- A tela foi conferida nos modos claro e escuro, em áreas estreita e ampla. Na
  largura ampla a grade assumiu duas colunas; em ambas as larguras o conteúdo
  permaneceu sem rolagem horizontal da página.
- A inspeção visual encontrou e corrigiu o estouro horizontal da grade estreita
  e a concordância da mensagem quando restava somente um tema.
- Os dados, imagens, aplicação e banco isolados usados apenas na prévia foram
  removidos ou encerrados após a verificação.

## Revisão da configuração do diagnóstico em 29/11/2026

- Na base `a8b76e0`, `mvnw verify` passou em 247 testes com PostgreSQL 18.6
  isolado, sem falhas, erros ou testes pulados. O teste de integração percorre
  primeiro o cadastro e o vínculo da amostra pela interface HTTP da equipe e
  depois a abertura do diagnóstico pelo aluno.
- Em um banco com um diagnóstico concluído na V11.1, a V12 preservou a
  resposta, o horário, o vínculo com o tema e a questão utilizada. A resposta
  passou a usar `EM_ESTUDO` e a questão passou a registrar o primeiro uso.
- No Edge, o monitor criou o tema, cadastrou uma questão e salvou a amostra.
  O professor conferiu o vínculo pela própria conta. Um aluno recém-matriculado
  abriu o diagnóstico automaticamente no login, viu a imagem, respondeu e
  concluiu. As telas foram conferidas nos modos claro e escuro a 360 e 1.366 px
  sem rolagem horizontal da página.
