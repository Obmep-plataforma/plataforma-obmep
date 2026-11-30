# T14 — Acompanhamento do progresso da turma

Implementação por Vinícius, com apoio do Claude, em 29/11/2026.
Branch: `feat/t14-acompanhar-turma`. Cobertura: RF22, RNF09 e RNF12.

## Comportamento

O item **Acompanhamento** do menu de monitores e professores abre
`/gestao/acompanhamento`. A página lista os alunos matriculados na edição
escolhida, em ordem alfabética, com dois indicadores dos dados calculados do §5.1:

- **Plano da semana:** itens concluídos divididos pelos itens daquela semana,
  como em "2 de 4 itens · 50%". Sem itens, aparece "Sem planejamento", e não 0%.
  Um plano com 0 de 4 itens concluídos continua diferente de uma semana sem plano.
- **Atividades realizadas:** total da edição. Conta as atividades distintas com
  pelo menos uma tentativa concluída. Refazer um simulado não conta de novo, e
  tentativa em andamento ou cancelada não conta. As listas fixas do T18 entram
  na mesma conta quando os alunos puderem resolvê-las.

O professor vê todas as edições. O monitor vê só as edições em que tem vínculo
ativo, inclusive as encerradas. O vínculo ativo segue o critério do T04 e das
listas do T18: marcado como ativo e dentro das próprias datas. O aluno recebe 403
(RNF12), e quem pede pelo endereço uma edição que não pode ver também recebe 403.
Uma conta inativa, ou que ainda não trocou a senha temporária, não vê nenhuma edição.

A página abre na edição vigente mais recente entre as visíveis ou, sem nenhuma
vigente, na mais recente. Um seletor troca a edição. A semana inicial é a atual,
no fuso de São Paulo. Uma edição encerrada abre na última semana dela, e o botão
do meio passa a se chamar **Última semana**. Os botões **Anterior** e **Próxima**
mudam a semana. O aluno com a conta inativada continua na lista, marcado como
**Inativo**, com os dados preservados. A matrícula desativada sai da lista. O
monitor sem vínculo vê um aviso.

Vinícius aprovou essas regras em 29/11/2026, depois da consulta ao documento de
projeto. A coluna **Acertos** do protótipo TEL-04 ficou para o T16, porque
depende de definir quais tentativas entram na média do aluno (Q09).

## Implementação e dependências

O pacote `acompanhamento` só lê dados. Uma única consulta calcula os indicadores
de todos os alunos da edição, sem uma consulta por aluno. Ela usa as matrículas
e os vínculos do T03, o plano semanal do T11 e as tentativas concluídas do T09
e do T10. O T14 não tem migração: o modelo lógico informa que o percentual
concluído é calculado e não tem tabela própria. A última migração da `main`
continua sendo a V12. A única mudança em arquivo compartilhado é uma linha em
`fragments/menu.html`. Os estilos ficam em `acompanhamento.css`, com as
variáveis de `aparencia.css`.

## Validação automatizada

Ambiente: Java 21.0.13.1, Maven Wrapper 3.10.0, Spring Boot 4.0.9 e PostgreSQL
18.6. A suíte usa o banco isolado `obmep_t14_test`, criado vazio para aplicar
todas as migrações da `main`.

```powershell
.\mvnw.cmd -B -ntp "-Dspring.profiles.active=dev" "-Dspring.datasource.url=jdbc:postgresql://localhost:5433/obmep_t14_test" verify
```

No macOS ou no Linux, use `./mvnw` com os mesmos parâmetros.

Os 26 testes novos do T14 estão em três classes:

- `ProgressoTurmaTests`, com 9 testes. Eles cobrem nenhum, alguns ou todos os
  itens concluídos, o arredondamento e "Sem planejamento" sem plano e com plano
  vazio. Cobrem também refazer, tentativa em andamento e cancelada, isolamento
  entre edições e a semana pedida. Por fim, cobrem a virada de domingo para
  segunda no fuso de São Paulo, a conta inativa, a matrícula desativada e a
  ordem alfabética com acentos.
- `AlcanceTurmaTests`, com 8 testes. Eles cobrem as edições do professor e do
  monitor, o vínculo inativo ou vencido e o monitor sem vínculo. Cobrem também
  o aluno, a conta inativa ou com senha temporária e a edição recusada pelo
  endereço. Por fim, cobrem a edição inicial e a última semana da edição
  encerrada.
- `AcompanhamentoWebTests`, com 9 testes. Eles cobrem a tabela, os perfis, o
  menu, o 403 e o aviso. Cobrem também o seletor, a navegação entre semanas, a
  edição encerrada, a edição sem alunos e os parâmetros inválidos.

Testes de mutação confirmaram as regras. Foram 15 alterações propositais no
cálculo, no alcance e na tela, e todas foram detectadas.

Resultado sobre a `main` `8ccf0fb`: **273 testes, 0 falhas, 0 erros**, dos quais
26 são novos do T14. O `verify` concluiu o empacotamento do JAR com **BUILD SUCCESS**.

O PostgreSQL local aceita 100 conexões, e cada contexto de teste e cada prévia
aberta reservam até 10. Com duas prévias abertas, um contexto de teste a mais
esgotou o limite ("too many clients already"). Por isso os testes web do T14
usam o mesmo contexto dos outros testes. Feche as prévias antes de rodar a
suíte inteira.

## Validação visual

A prévia rodou em `localhost:8099`, com o banco próprio `obmep_t14_previa`. Ele
tem alunos fictícios com planos e simulados nas semanas de 23/11 e 30/11/2026,
além de uma edição de 2025 encerrada. Pelo HTTP, com contas próprias de
verificação, o painel mostrou:

- os indicadores esperados de cada aluno;
- a última semana da edição encerrada;
- o aviso do monitor sem vínculo;
- o 403 do aluno e da edição sem permissão.

A página foi capturada no Chrome sem janela, nos modos claro e escuro, a 360 e
1.366 px (RNF07 e RNF14). Na primeira captura a 360 px, os botões de semana não
cabiam numa linha, e palavras quebravam no meio. A navegação saiu do cartão,
como no plano semanal, e a tabela passou a quebrar só entre palavras. O texto
secundário tem contraste de pelo menos 6,9:1 nos dois modos. Falta conferir no
navegador da equipe e no celular.

## Tempo de carregamento (RNF09)

Em 29/11/2026, a página foi medida com uma turma maior que a do protótipo, que
tem 32 matriculados. A turma medida tem 40 alunos, 2.600 itens de plano em 13
semanas, 120 simulados e 180 tentativas concluídas. O aplicativo e o banco
rodaram num MacBook com Apple M5 e macOS 26.6.2. O Chrome 158 sem janela abriu
a página cinco vezes por condição de rede, com o cache desligado e a rede
emulada pelo protocolo de depuração.

| Condição de rede | HTML recebido | Página montada | Carregamento completo |
|---|---|---|---|
| Sem limite | 7 ms | 13 ms | 13 ms |
| 1,6 Mbit/s com 150 ms de latência | 233 ms | 363 ms | 383 ms |
| 400 kbit/s com 400 ms de latência | 712 ms | 1.009 ms | 1.101 ms |

Os valores são medianas. A página tem 14,8 KB de HTML e 9 KB de CSS e
JavaScript, sem compressão e sem imagens. Em 20 pedidos seguidos, o servidor
respondeu com mediana de 5,3 ms. A medição emula a rede, com o servidor na mesma
máquina. A conexão real de um celular com o notebook da apresentação fica para
o T15.

## Pendências

- A coluna Acertos da TEL-04 e o detalhamento por aluno (RF23) ficam com o T16 (Q09).
- As listas fixas entram na contagem quando o aluno puder resolvê-las (T18, PR #35).
- A conferência no navegador da equipe e no celular fica para a revisão do PR.
