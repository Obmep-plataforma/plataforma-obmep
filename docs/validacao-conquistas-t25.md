# T25 · Conquistas no perfil do aluno

O T25 cobre o RF30. O aluno abre **Minha conta** no menu para consultar as
conquistas que já obteve, com a data de cada uma. Se ainda não tiver nenhuma,
a tela oferece atalhos para o diagnóstico e os simulados.

## Catálogo proposto para Q11

| Conquista | Critério e data |
| --- | --- |
| Primeiro diagnóstico | Data da primeira conclusão de um diagnóstico. |
| Primeiro simulado | Data da primeira conclusão de um simulado pessoal. |
| Três simulados | Data em que o aluno concluiu o terceiro simulado pessoal distinto. |

Cada conquista aparece uma vez por conta e inclui o histórico de edições
encerradas. Refazer um diagnóstico ou simulado mantém a data da primeira
conclusão. A contagem usa a identidade da atividade, por isso um simulado
refeito continua sendo uma única atividade. As datas seguem o fuso de São Paulo.

O catálogo é calculado a partir das conclusões registradas no banco. Assim, as
conquistas de quem já estudava aparecem na primeira consulta e a entrega
dispensa uma migração. A regra usa a identidade autenticada para consultar
somente o histórico da própria conta. A proposta segue para revisão da Q11
pela equipe e pela extensão.

## Plano de implementação

1. Consultar os marcos de diagnóstico e simulado por conta e testar datas,
   repetição, mudança de edição e isolamento entre alunos.
2. Exibir o resultado em **Minha conta** e testar o estado vazio, a releitura
   e as permissões do perfil.
3. Rodar a suíte completa, conferir o fluxo no navegador e registrar o aceite
   a verificar na revisão.

## Validação executada

Em 30/11/2026, o Maven Wrapper concluiu `clean verify` no Java 21.0.9 e no
PostgreSQL 15.19 isolado. O build gerou o JAR com **319 testes aprovados, sem
falhas, erros ou testes pulados**. Os oito casos do T25 cobrem os critérios
do catálogo, as conclusões repetidas, a data na virada do dia, a mudança de
edição, a autenticação e o acesso de cada perfil.

Em uma prévia com dados fictícios, o Chrome exibiu a conta sem histórico e a
conta com dois marcos. O aluno concluiu o terceiro simulado pelo fluxo normal,
reabriu **Minha conta** e encontrou a nova conquista. Ao refazer o simulado e
recarregar a página, a mesma conquista e a data original foram preservadas.
A tela foi conferida nos modos claro e escuro a 360 e 1.366 px, sem rolagem
horizontal.

## Roteiro de aceite

1. Entre com um aluno sem histórico e abra **Minha conta**. Confira a
   orientação para obter a primeira conquista.
2. Conclua um diagnóstico e três simulados diferentes. Confira os três
   marcos e as datas em **Minha conta**.
3. Refaça um dos simulados, recarregue o perfil e confirme que os marcos
   continuam aparecendo uma vez com as datas iniciais.
4. Entre com outra conta de aluno. Confira que ela vê apenas seu histórico.
