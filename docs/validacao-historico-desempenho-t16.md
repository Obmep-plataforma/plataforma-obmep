# T16 — Histórico de simulados e desempenho por tema

Implementação por Vinícius, com apoio do Codex, em 29/11/2026.
A entrega cobre RF13 e RF23 e acrescenta **Acertos** ao painel da turma.

## Histórico do aluno

Em **Meus simulados**, o aluno abre **Ver histórico** para consultar as
tentativas concluídas dos próprios simulados, inclusive em edições encerradas.
O histórico mostra o título, o número da tentativa, a edição e a data de
conclusão no horário de São Paulo. Ao escolher uma tentativa, o aluno vê o
resultado e o gabarito daquela conclusão, mesmo que já tenha refeito o simulado.
O resultado imediato continua disponível ao finalizar ou no detalhe do simulado.

## Acompanhamento da equipe

Em **Acompanhamento**, a coluna **Acertos** mostra quantas questões cada aluno
acertou e respondeu na edição. **Ver desempenho** abre o detalhe por tema.
Ao voltar ao painel, a edição e a semana selecionadas são recuperadas.
Valem as permissões do T14. Professores consultam todas as edições e monitores
consultam as edições em que têm vínculo ativo.

A decisão da Q09 aplica estas regras:

- Conta a última tentativa concluída de cada atividade do aluno na edição,
  incluindo listas fixas quando houver conclusões. Refazer uma atividade
  substitui sua contribuição quando a nova tentativa é concluída.
- O total soma os acertos e as respostas antes de calcular o percentual.
  Uma atividade com 1 acerto em 2 questões e outra com 1 acerto em 1 questão
  dão 2 acertos em 3 questões, ou 67%.
- Cada resposta conta uma vez no total e uma vez em cada tema da questão.
  A correção usa o gabarito da versão respondida.
- O detalhe mostra temas ativos e mantém temas inativados que têm respostas.
  **Sem respostas** indica ausência de dados. **0%** indica que houve respostas
  e nenhuma estava correta.

## Validação automatizada

A branch foi atualizada sobre a `main` `a730b00`, que inclui o T17 e o T22.
O T16 usa as tabelas existentes. A V13 vem do controle de tempo do T17.

No PostgreSQL 18.6, as 13 migrações existentes foram aplicadas até a V13
em um banco isolado criado vazio para o T16. O comando abaixo, com Java 21,
aprovou **308 testes** e gerou o JAR com **BUILD SUCCESS**.

```bash
./mvnw -B -ntp -Dspring.profiles.active=dev \
  -Dspring.datasource.url=jdbc:postgresql://localhost:5433/obmep_t16_integrado_test \
  -Dspring.datasource.hikari.maximum-pool-size=5 clean verify
```

Os testes do T16 cobrem o histórico e a seleção de uma tentativa concluída,
repetições, edições encerradas, acesso por perfil, acertos sem duplicação,
questões com dois temas, versão da questão e retorno ao painel com a mesma
semana. A integração com o T17 também foi testada. O resultado mais recente
permite continuar a tentativa pausada do mesmo simulado. Os testes do T22
confirmam que o CSV mantém os campos e valores acordados para o relatório.

## Conferência no navegador

A conferência usou o Chrome 158.0.8127.37 nos modos claro e escuro, com a janela
a 360 e 1.366 px (RNF07 e RNF14). Foram abertos **Meus simulados**, o histórico,
o resultado de uma tentativa, o painel da turma e o desempenho por tema. O
ensaio rodou com o JAR após a integração com o T17, com a V13 aplicada ao
banco de prévia. As cinco telas e suas rotas mantiveram o mesmo código após
a entrada do T22.

- No histórico, foram abertos dois resultados do mesmo simulado. Os placares
  foram 2 de 2 e 1 de 2, e o histórico também mostrou a edição encerrada.
- No painel, os alunos de ensaio mostraram 2 de 3 (67%), **Sem respostas**
  e 0 de 1 (0%). A tabela de desempenho mostrou acertos nos dois temas da
  questão e preservou a edição e a semana ao voltar.
- Com 360 px, os indicadores do painel aparecem abaixo do nome do aluno.
  As telas foram conferidas sem rolagem horizontal, e o acesso ao histórico
  também foi exercitado pelo teclado.

## Integração com o plano semanal em 30/11/2026

A atualização para a `main` `e4f2d6c` combinou **Voltar ao plano semanal** e
**Ver histórico** na tela **Meus simulados**. O `clean verify` aprovou
**311 testes** no PostgreSQL isolado e gerou o JAR. A conferência no Chrome
repetiu a navegação entre plano, simulados e histórico nos modos claro e
escuro, a 360 e 1.366 px (RNF07 e RNF14).
