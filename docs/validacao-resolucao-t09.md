# T09 — Resolução do simulado

Implementação por Vinícius, com apoio do Claude, em 29/11/2026.
Branch: `feat/t09-responder-simulado`. Cobertura: RF10, RNF03, RNF12, RNF13,
RNF15 e RNF18.

## Comportamento

No detalhe do simulado, o aluno clica em **Resolver simulado**. A resolução
segue estas regras:

- Começar cria a tentativa nº 1 ou continua a que está em andamento. Cada
  simulado tem no máximo uma tentativa em andamento por aluno.
- Ao começar, o uso das versões das questões é registrado pelo contrato
  `UsoQuestoes` do T07, antes que qualquer imagem seja entregue.
- A tela `/simulados/{id}/resolver` mostra uma questão por vez: a origem
  (número, ano, fase e nível), a imagem com o link **Ampliar imagem**, as
  alternativas de A a E, **Salvar resposta**, anterior e próxima e o mapa do
  simulado. No mapa, o sinal ✓ marca as questões respondidas.
- Cada resposta é gravada no servidor ao salvar. A tela confirma a gravação e
  passa para a próxima questão. O aluno pode trocar a alternativa até finalizar.
- Quem volta sem escolher a questão cai na primeira sem resposta, com as
  respostas já gravadas.

A imagem da questão vai só para o dono do simulado, depois que ele começa a
tentativa. Nenhuma tela ou resposta do servidor leva o gabarito. Outro aluno
não começa, não responde e não vê a imagem. Monitor e professor não acessam as
rotas do aluno. Só responde quem tem matrícula vigente na edição do simulado, e
só um simulado no estado PUBLICADA pode ser começado e respondido. Com a edição
encerrada ou o simulado fora desse estado, o detalhe oferece **Ver respostas** e
a tela fica só para consulta. Se o aluno tentar salvar sem tentativa em
andamento, volta ao detalhe com o aviso "Comece o simulado para responder.". O painel do T12 leva cada simulado recente ao detalhe, onde
ficam **Resolver** e **Continuar**.

## Dependências e migração

O T09 usa o simulado e a ordem das questões do T08, a matrícula do T03, as
imagens do acervo do T06 e o contrato de uso do T07. A migração
`V09__criar_tentativa_e_resposta.sql` cria `tentativa` e `resposta` conforme o
dicionário de dados, com as entidades JPA no mesmo passo. O banco garante:

- No máximo uma tentativa em andamento por atividade e participação.
- Um número único por tentativa e uma resposta por questão, de A a E.
- Tempo acumulado não negativo.
- Tentativa concluída com data de conclusão e cancelada com data de
  cancelamento. Essas duas regras não constam do dicionário e preparam o T10.

A V09 também cria um índice em `resposta.atividade_questao_id`, para as
consultas por questão do T10 e a verificação da chave estrangeira. O serviço e
o modelo `Tentativa` exigem que a questão respondida pertença à atividade da
tentativa. A trava da matrícula coloca em fila os pedidos
simultâneos do mesmo aluno. O tempo acumulado fica em 0 até o cronômetro do
T17 (Q06). A finalização e a correção ficam para o T10.

## Validação automatizada

Ambiente: Java 21.0.13.1, Maven Wrapper 3.10.0, Spring Boot 4.0.9 e PostgreSQL
18.6. A suíte usa o banco isolado `obmep_t09_test`, criado vazio para aplicar
V1–V5, V07, V08 e V09.

```powershell
.\mvnw.cmd -B -ntp "-Dspring.profiles.active=dev" "-Dspring.datasource.url=jdbc:postgresql://localhost:5433/obmep_t09_test" verify
```

No macOS ou no Linux, use `./mvnw` com os mesmos parâmetros.

Os 42 testes do T09 exercitam:

- As regras da V09, o mapeamento JPA, a troca de alternativa e a questão de outra atividade.
- Começar e continuar a mesma tentativa e o registro de uso só das questões do simulado.
- A alternativa inválida, a questão fora do simulado e a resposta antes de começar.
- O outro aluno, o monitor, a edição encerrada, a matrícula inativa e o simulado de edição anterior.
- A nova tentativa depois de uma concluída, com respostas separadas.
- O simulado fora do estado PUBLICADA e o aviso ao salvar sem tentativa em andamento.
- Dois cliques simultâneos em começar e dois envios simultâneos da mesma questão.
- As telas, a imagem entregue só ao dono após o início, o gabarito ausente, os
  perfis, o CSRF e o retorno à primeira questão sem resposta.

Resultado sobre a `main` `99dca5e`: **176 testes, 0 falhas, 0 erros**, dos quais
42 são do T09. Uma revisão de código do PR pediu três ajustes, já incluídos: a
regra do estado PUBLICADA, o aviso ao salvar sem tentativa e o índice da V09. O `verify` concluiu o empacotamento do JAR com **BUILD SUCCESS**.

## Validação visual

A prévia rodou em `localhost:8098`, com o banco próprio `obmep_t09_previa` e a
questão 1 da OBMEP 2024 (1ª fase, Nível 3) como imagem. Pelo HTTP, o aluno de
prévia gerou um simulado de 4 questões, começou a tentativa e respondeu duas
questões. A questão 1 voltou com a alternativa marcada, o detalhe passou a
oferecer **Continuar simulado** e a imagem respondeu HTTP 200 só para o dono.

A tela de resolução e o detalhe foram capturados no Chrome sem janela, nos
modos claro e escuro, a 360 e 1.366 px (RNF07 e RNF14). Na conferência, as
alternativas passaram para uma grade de cinco colunas, para caberem numa linha
no celular, e o botão do detalhe ganhou espaço antes da lista. A conferência no
navegador da equipe e no celular fica para a revisão do PR.

## Pendências

- Finalizar, corrigir e mostrar o resultado é o T10.
- O cronômetro e a retomada com controle de tempo são o T17 (Q06).
- O painel do T12 ainda não diferencia simulado novo de simulado em andamento.
