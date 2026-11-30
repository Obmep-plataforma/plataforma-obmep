# T12 — Painel inicial do aluno

A entrega cobre o RF21 e os RNF01, RNF02, RNF07, RNF14 e RNF16
para as funções disponíveis. Os dados vêm da matrícula vigente, do plano
semanal (T11) e dos simulados pessoais (T08).

## Comportamento

- Com senha definitiva, o aluno abre o **Plano semanal**. Se o diagnóstico
  inicial estiver disponível e pendente, o login abre o diagnóstico primeiro.
  **Continuar depois** abre o plano. O endereço anterior, `/estudo/painel`,
  redireciona para o plano semanal. Professor e monitor acessam **Minha conta**.
- A semana vai de segunda a domingo no fuso `America/Sao_Paulo`. A primeira
  tela mostra o total concluído e os estudos por dia com sua situação. O aluno
  pode criar e concluir itens na própria tela. Sem matrícula ativa, a página
  orienta a procurar o monitor.
- O menu do aluno dá acesso direto a **Plano semanal**, **Simulados**,
  **Diagnóstico** e **Materiais**.
- **Simulados recentes** mostra até três simulados disponíveis da mesma
  matrícula na semana atual, em ordem do mais recente para o mais antigo.
  O bloco abre automaticamente quando contém uma tentativa em andamento.
  **Continuar simulado** retoma essa tentativa e **Simulados** no menu abre a
  lista e o formulário de geração.
- Na semana atual, o plano oferece o diagnóstico pendente ou as recomendações
  do resultado vigente.

## Validação em 29/11/2026

- `439c648` integrou a semana e os estados do plano. A execução focada aprovou
  41 testes de calendário, estudo, login e simulados.
- `312be84` integrou os simulados e passou no `mvnw.cmd -o -B -ntp verify`
  com **134 testes, zero falhas, erros ou testes pulados**. Ambiente Java 21.0.9,
  Spring Boot 4.0.9 e PostgreSQL 15.19 isolado, com ICU `pt-BR`,
  sete migrações Flyway até V08 e validação do esquema pelo Hibernate.
- Os testes cobrem semana vazia, parcial e concluída, mudança de semana no
  fuso do projeto, conta ou edição diferente, matrícula inativa, ordenação
  e limite da lista, simulado indisponível e links para os destinos reais.
  Na primeira execução completa, o locale `C` do banco temporário ordenou
  “Geometria” antes de “Álgebra” no teste preexistente de T08. O teste passou
  com a ordenação em português, sem alteração da produção para esse caso.
- No Chrome, com dados de prévia em banco separado, foram exercitados login,
  troca obrigatória de senha, geração e abertura de simulado, navegação para
  uma pendência e atualização do painel após concluí-la. A leitura e a
  disposição dos controles foram conferidas a 360 e 1.366 px, nos modos
  claro e escuro.
