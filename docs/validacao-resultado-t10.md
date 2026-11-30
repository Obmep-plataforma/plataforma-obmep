# T10 — Conclusão e resultado do simulado

Implementação por Vinícius, com apoio do Claude, em 29/11/2026.
Branch: `feat/t10-concluir-simulado`. Cobertura: RF11, RNF04 e RNF13.

## Comportamento

Na tela de resolução, o mapa do simulado fica acima da questão, com o total de
respondidas e o botão **Finalizar simulado**. A finalização segue estas regras:

- A confirmação informa quantas questões foram respondidas. Se faltar alguma,
  lista as pendentes, com atalho para cada uma, e não permite confirmar. Com
  tudo respondido, avisa que as respostas ficarão travadas e que o gabarito
  será liberado.
- Finalizar grava a data de conclusão e trava as respostas. Finalizar de novo
  leva ao mesmo resultado, sem alterar a data nem as respostas.
- O resultado aparece logo após a finalização (RNF04) e segue os dados
  calculados do §5.1. A pontuação conta as respostas iguais ao gabarito da
  versão usada. O percentual divide os acertos pelas questões respondidas. No
  desempenho por tema, uma questão com vários temas conta para todos.
- O gabarito aparece somente depois da conclusão (RNF13), no resultado e na
  revisão de cada questão. Não há comentário, porque a explicação final depende
  da extensão (Q06).
- **Refazer simulado** cria a tentativa seguinte, com as mesmas questões, e
  cada tentativa guarda o próprio resultado. Durante a nova tentativa, o
  detalhe oferece **Continuar simulado** e **Ver último resultado**.
- Salvar depois de finalizar avisa que o simulado já foi finalizado e indica
  refazer.

Com a edição encerrada, o resultado continua disponível, sem **Refazer**. Outro
aluno não vê o resultado, e monitor e professor não acessam as rotas do aluno.

## Dependências

O T10 usa a tentativa e as respostas do T09, o simulado do T08, as versões do
T07 e os temas das questões do T06. A questão usada fica imutável, e uma correção
do T07 cria outra versão. Por isso, o resultado antigo não muda. O T10 não tem
migração. O resultado é calculado, como no §5.1, e a V09 já tem `concluida_em` e
a regra que exige a data na tentativa concluída.

A pedido de Vinícius, a tela de resolução passou a mostrar o mapa acima da
questão. As alternativas A–E ganharam estilo próprio, porque o PR #28 removeu a
classe `.opcoes` que elas reaproveitavam e as letras tinham ficado abaixo dos botões.

## Validação automatizada

Ambiente: Java 21.0.13.1, Maven Wrapper 3.10.0, Spring Boot 4.0.9 e PostgreSQL
18.6. A suíte usa o banco isolado `obmep_t10_test`, criado vazio para aplicar
todas as migrações da `main`.

```powershell
.\mvnw.cmd -B -ntp "-Dspring.profiles.active=dev" "-Dspring.datasource.url=jdbc:postgresql://localhost:5433/obmep_t10_test" verify
```

No macOS ou no Linux, use `./mvnw` com os mesmos parâmetros.

Os 26 testes novos do T10 exercitam:

- A conclusão no modelo, a data gravada uma vez e a recusa de conclusão incompleta.
- As pendentes informadas, a finalização repetida, as respostas travadas e a
  finalização sem tentativa.
- O outro aluno, o monitor, a edição encerrada e dois cliques simultâneos em finalizar.
- Refazer depois da conclusão, com respostas separadas e o resultado da última
  tentativa concluída.
- A pontuação, o percentual e o desempenho por tema de uma questão com dois temas.
- O resultado inalterado por uma nova versão da questão, pela edição encerrada
  ou por um tema inativado.
- O gabarito ausente antes da conclusão, as telas, a confirmação, o resultado,
  a revisão, o detalhe, os perfis e o CSRF.

Um teste da resolução confere que o mapa vem antes da questão. Três testes de
mutação confirmaram as regras de finalização repetida, no serviço e no modelo,
e a regra do gabarito antes da conclusão.

Resultado sobre a `main` `1d71463`: **246 testes, 0 falhas, 0 erros**, dos quais
26 são novos do T10. O `verify` concluiu o empacotamento do JAR com **BUILD SUCCESS**.

## Validação visual

A prévia rodou em `localhost:8098`, com o banco próprio `obmep_t10_previa` e a
questão 1 da OBMEP 2024 como imagem. Pelo HTTP, o aluno de prévia respondeu,
confirmou a finalização, recebeu o resultado de 2 de 4 (50%) e refez o simulado.

A confirmação, o resultado, a revisão com gabarito, o detalhe e a resolução com
o mapa acima foram capturados no Chrome sem janela, nos modos claro e escuro, a
360 e 1.366 px (RNF07 e RNF14). Acerto e erro aparecem em texto e cor. A
conferência no navegador da equipe e no celular fica para a revisão do PR.

## Pendências

- O cronômetro e a retomada com controle de tempo são o T17 (Q06).
- O histórico de tentativas e o desempenho agregado por tema são o T16 (Q09).
- O cancelamento de tentativa, previsto no dicionário, ainda não tem tela.
