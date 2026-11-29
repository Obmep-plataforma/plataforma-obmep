# T08 — Simulado pessoal

Implementação por Vinícius, com apoio do Claude, em 29/11/2026.
Branch: `feat/t08-gerar-simulado`. Cobertura: RF09, com as regras de Q07.

## Comportamento

O aluno acessa **Minha conta → Meus simulados** (`/simulados`). No formulário,
ele escolhe um ou mais temas ativos, uma dificuldade e a quantidade, de 1 a 20.
A geração segue estas regras:

- Entram as questões ativas da primeira fase que têm pelo menos um dos temas
  e a dificuldade escolhida. O nível da prova não é filtro.
- O sorteio não repete questões, e a ordem sorteada fica gravada no simulado.
- O simulado pertence à participação do aluno na edição vigente mais recente,
  com o mesmo critério de T03 e T11. O primeiro e o último dia da edição contam.
- Com acervo insuficiente, a geração é barrada e nenhum simulado é criado. A
  mensagem informa quantas questões existem para os filtros escolhidos.

O título lista os temas, como em "Simulado de Álgebra e Geometria", e a
descrição registra a dificuldade e os temas. Depois de gerar, o aluno vê o
detalhe com as questões na ordem do simulado. Cada questão mostra o número
original, o ano, a fase e o nível da prova de origem. O gabarito não aparece.
A lista mostra os simulados da matrícula vigente, do mais recente ao mais antigo.

Somente o perfil aluno acessa `/simulados`. Outro aluno recebe 404 ao abrir um
simulado alheio. Sem matrícula ativa, a tela explica a situação e recusa a
geração. Dois alunos podem receber as mesmas questões, porque cada simulado é
sorteado só a partir do acervo.

## Dependências e migração

O T08 usa a participação de T03, os temas de T05, o acervo de T06 e as versões
de T07. Uma revisão de T07 retira a versão anterior, e o sorteio considera só
questões ativas. Pelo contrato de `UsoQuestoes` do T07, o uso da questão é
registrado ao iniciar a tentativa, no T09. A geração não expõe o enunciado.

A migração `V08__criar_atividade_e_atividade_questao.sql` cria `atividade` e
`atividade_questao` conforme o dicionário de dados, com as entidades JPA no mesmo
passo. O banco barra simulado sem aluno destinatário, lista com destinatário,
questão repetida, posição repetida e ordem menor que 1. As tabelas `tentativa`
e `resposta` ficam para o T09. A migração começou como V6 e passou a V08 antes
da integração, depois da V07 do T07. Assim, bancos que já aplicaram a V07 não
precisam de execução fora de ordem.

O enum `Dificuldade` do módulo de questões passou a ser público para o simulado
usar os mesmos rótulos do acervo.

## Validação automatizada

Ambiente: Java 21.0.13.1, Maven Wrapper 3.10.0, Spring Boot 4.0.9 e PostgreSQL
18.6. A suíte usa o banco isolado `obmep_t08_test`, criado vazio para aplicar
V1–V5, V07 e V08.

```powershell
.\mvnw.cmd -B -ntp "-Dspring.profiles.active=dev" "-Dspring.datasource.url=jdbc:postgresql://localhost:5433/obmep_t08_test" verify
```

No macOS ou no Linux, use `./mvnw` com os mesmos parâmetros.

Os 33 testes do T08 exercitam:

- As regras da V08, o mapeamento JPA e a ordem gravada das questões.
- A seleção sem repetição, a questão com dois temas e os filtros de questão
  ativa, primeira fase e dificuldade.
- O bloqueio por acervo insuficiente, com e sem questões disponíveis.
- Os limites de 1 e 20 questões, o tema inativo ou inexistente e a dificuldade ausente.
- O monitor sem matrícula, a troca de senha pendente, a matrícula inativa e a vigência da edição.
- Dois pedidos simultâneos do mesmo aluno, com transações independentes e limpeza dos dados.
- As telas, a mensagem que mantém as escolhas, o simulado alheio, os perfis,
  o primeiro acesso, o CSRF e o atalho em Minha conta.

Resultado sobre a `main` `c4dfca3`: **130 testes, 0 falhas, 0 erros**, dos quais
33 são do T08. O `verify` concluiu o empacotamento do JAR com **BUILD SUCCESS**.

## Validação visual

A prévia rodou em `localhost:8098`, com o banco próprio `obmep_t08_previa` e um
aluno de prévia. Pelo HTTP, o aluno entrou, gerou um simulado de 6 questões e
recebeu a mensagem de acervo insuficiente com uma única questão disponível.

As telas Meus simulados e o detalhe foram capturadas no Chrome sem janela, nos
modos claro e escuro, a 360 e 1.366 px (RNF07 e RNF14). Na largura de 360 px,
a página ficou num quadro dessa largura, porque o Chrome sem janela não abre
janelas tão estreitas. O menu, a mensagem de erro, os temas e a lista se
ajustaram sem corte. A conferência no navegador da equipe e no celular fica
para a revisão do PR.

### Padronização do formulário de geração

Em 29/11/2026, a branch `feat/t08-padronizar-gerar-simulado` aproximou o
formulário do padrão dos filtros do acervo. Tema, dificuldade, quantidade e a
ação de gerar ficam alinhados em uma faixa larga. A dificuldade passou de
botões de opção para um seletor. Os temas usam um seletor expansível com caixas
de seleção, preservando a escolha de um ou mais temas prevista no T08.

O formulário passa a duas colunas em larguras intermediárias e a uma coluna em
360 px. A prévia local descartável foi conferida nos modos claro e escuro em
1.280 e 360 px, incluindo o seletor fechado, aberto e com tema marcado. Não
houve corte ou sobreposição. Os 9 testes de `SimuladosWebTests` passaram e
também verificam a nova estrutura, a ausência dos botões de opção e a
preservação das escolhas após erro de acervo insuficiente.

## Pendências

- O detalhe ainda não mostra a imagem das questões nem permite responder. Isso é
  o T09, que também registra o uso das questões.
- Um novo simulado pode repetir questões de simulados anteriores do mesmo aluno.
- Dois cliques seguidos em **Gerar simulado** geram dois simulados.
