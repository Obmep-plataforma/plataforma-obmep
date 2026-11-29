# T11 — Plano semanal

Implementação por João Lucas, com apoio do Codex, em 28/11/2026.
Branch: `feat/t11-plano-semanal`. Cobertura: RF19 e RF20.

## Comportamento

O aluno acessa **Minha conta → Meu plano semanal** (`/estudo/plano-semanal`).
A semana vai de segunda a domingo no fuso `America/Sao_Paulo`. É possível
navegar entre semanas, adicionar uma descrição de até 255 caracteres com tema
ativo opcional e marcar/desmarcar cada item. Semanas passadas são somente leitura.
A partir dos cartões da semana atual ou de uma futura, o lápis permite trocar,
vincular ou desvincular o tema, preservando a descrição, o dia e a conclusão.
A lixeira pede confirmação e remove o item do plano. Os totais são recalculados
na consulta seguinte. A edição e a exclusão usam os dados já existentes da V4.
A conclusão registra o instante da ação, independentemente do dia planejado;
reenviar a marcação não substitui esse instante. Tema inativado mantém o vínculo
dos itens anteriores, mas não pode ser escolhido para um novo item.

Cada plano pertence à participação do aluno na edição ativa e vigente mais recente,
conforme o contrato de T03. Sem matrícula ativa, a tela explica a situação e
recusa gravações. Professor e monitor não acessam o plano pessoal do aluno.
Alterações verificam a conta, a participação e a posse do item no servidor.

## Dependências e migração

T03 (#9) e T05 (#11) estão na `main` em `dd3e17d`, base do rebase de T11.
A migração `V4__criar_plano_semanal.sql` depende de `tema` (V2/T05) e
`participacao_aluno` (V3/T03). Para bancos que já aplicaram V3 sem V2, consulte
o [procedimento de atualização de T05](validacao-temas-t05.md#quem-já-executou-t03-antes-de-t05).

Conferir novamente os números de migração antes do merge, inclusive com T06.
Não alterar migrações já aplicadas em ambiente compartilhado. Há unicidade por
participação/semana; as gravações são serializadas pela participação para evitar
criação concorrente duplicada. Entidades e migração foram entregues juntas.

O rebase preservou as permissões de gestão, temas e estudo em `Seguranca.java`,
restaurou o atalho do aluno em `usuario/inicio.html` e manteve as referências de
T05 e T11 no README.

## Validação automatizada

Ambiente: Java 21.0.12.1, Maven Wrapper 3.10.0, Spring Boot 4.0.9 e PostgreSQL
18.7. Nenhuma troca de framework, banco ou esquema de teste adaptado.

A validação após o rebase usa a branch baseada na `main` integrada e o banco
isolado `obmep_t11_pr10_rebase`, criado vazio para aplicar V1–V4.

```powershell
.\mvnw.cmd -B -ntp "-Dspring.profiles.active=dev" "-Dspring.datasource.url=jdbc:postgresql://localhost:5433/obmep_t11_pr10_rebase" verify
```

Os testes exercitam:

- Domingo/segunda, troca de mês e virada de dia no fuso do projeto.
- Texto livre e tema, reabertura do contexto JPA, marcação/desmarcação e horário.
- Semana vazia sem criação de registro, semana passada protegida e separação por edição.
- Conta/matrícula inativa, item de outro aluno, perfis, primeiro acesso e CSRF.
- Validação de descrição, data e tema; escape de texto na tela.
- Duas criações simultâneas com um plano e os dois itens persistidos.
- Renderização Thymeleaf dos sete dias em português, navegação ISO e atalho por perfil.

Resultado após o rebase: **52 testes, 0 falhas, 0 erros**, dos quais 23 são do
T11. Os testes de migração de T05 foram ajustados para reproduzir os cenários
de V1–V3 com os SQL originais. A inicialização da aplicação no banco isolado
aplicou V1–V4 e o `verify` validou esse esquema. Os testes de dados comuns usam
rollback. O ensaio concorrente usa transações independentes e remove somente
suas próprias linhas ao terminar.

O comando `verify` concluiu o empacotamento do JAR com **BUILD SUCCESS**.

Na primeira execução, o teste identificou a representação UTC do instante lido
do PostgreSQL; a visão passou a converter para São Paulo. O teste da tela também
identificou data localizada no redirecionamento; passou a usar ISO explicitamente.
Ambos foram corrigidos e os cenários passaram.

Durante a implementação, T03 recebeu a correção de vigência de edição em
`6104679`. O T11 foi alinhado ao critério e recebeu teste para edição futura,
encerrada e data final inclusiva. A suíte final já contempla essa atualização.

## Validação da edição dos itens

Em 29/11/2026, `verify` aprovou 66 testes e empacotou o JAR com Java 21
e PostgreSQL 18.6 isolado. Os testes web cobrem trocar, vincular e desvincular
temas, conservar a conclusão, manter um tema inativo já associado, confirmar
a exclusão, atualizar o resumo e recusar alterações em itens alheios,
em outras semanas ou sem o token do formulário. Semanas passadas permanecem
disponíveis para consulta.

Na prévia local, foram conferidos os cartões a 360 e 1.366 px. O seletor abriu
com o tema atual e salvou a troca e a desvinculação. A lixeira abriu a
confirmação, e o cancelamento preservou o item.

## Limites e próximo passo

Na entrega original, a renderização e os fluxos HTTP foram exercitados por
MockMvc, com templates reais e banco PostgreSQL.
O dashboard de T12 e o acompanhamento da turma de T14 continuam fora deste card.
O ensaio da jornada completa permanece como verificação manual.
