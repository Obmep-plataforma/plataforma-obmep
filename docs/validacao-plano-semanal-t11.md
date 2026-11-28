# T11 — Plano semanal

Implementação por João Lucas, com apoio do Codex, em 28/11/2026.
Branch: `feat/t11-plano-semanal`. Cobertura: RF19 e RF20.

## Comportamento

O aluno acessa **Minha conta → Meu plano semanal** (`/estudo/plano-semanal`).
A semana vai de segunda a domingo no fuso `America/Sao_Paulo`. É possível
navegar entre semanas, adicionar uma descrição de até 255 caracteres com tema
ativo opcional e marcar/desmarcar cada item. Semanas passadas são somente leitura.
A conclusão registra o instante da ação, independentemente do dia planejado;
reenviar a marcação não substitui esse instante. Tema inativado mantém o vínculo
dos itens anteriores, mas não pode ser escolhido para um novo item.

Cada plano pertence à participação do aluno na edição ativa e vigente mais recente,
conforme o contrato de T03. Sem matrícula ativa, a tela explica a situação e
recusa gravações. Professor e monitor não acessam o plano pessoal do aluno.
Alterações verificam a conta, a participação e a posse do item no servidor.

## Dependências e migração

**Integrar T05 (#8), depois T03 (#9), antes deste card.** A branch do T11
contém somente suas alterações, sobre `56cb7c4`; não incorpora os commits
dos PRs da equipe. A migração `V4__criar_plano_semanal.sql` depende de
`tema` (V2/T05) e `participacao_aluno` (V3/T03). Executar a branch isolada
em um banco vazio antes dessas dependências não é suportado.

Conferir novamente os números de migração antes do merge, inclusive com T06.
Não alterar migrações já aplicadas em ambiente compartilhado. Há unicidade por
participação/semana; as gravações são serializadas pela participação para evitar
criação concorrente duplicada. Entidades e migração foram entregues juntas.

Ao atualizar a branch com as dependências integradas, conciliar `Seguranca.java`
e `usuario/inicio.html`: preservar as permissões de gestão/temas e o atalho do
aluno para o plano. O menu comum de T03 pode receber esse atalho na integração.

## Validação automatizada

Ambiente: Java 21.0.12.1, Maven Wrapper 3.10.0, Spring Boot 4.0.9 e PostgreSQL
18.7. Nenhuma troca de framework, banco ou esquema de teste adaptado.

Foi montada uma worktree local de validação com T03 em `6104679` e T05 em
`b172714`, conciliando segurança e navegação. O código e os testes do T11 foram
copiados para essa combinação. O banco separado `obmep_t11_test` recebeu as
migrações originais V1–V4; o banco de desenvolvimento não recebeu a V4.

Comando na cópia de validação (ou, após integrar as dependências, nesta branch):

```powershell
.\mvnw.cmd -B -ntp "-Dspring.profiles.active=dev" "-Dspring.datasource.url=jdbc:postgresql://localhost:5433/obmep_t11_test" verify
```

Os testes exercitam:

- Domingo/segunda, troca de mês e virada de dia no fuso do projeto.
- Texto livre e tema, reabertura do contexto JPA, marcação/desmarcação e horário.
- Semana vazia sem criação de registro, semana passada protegida e separação por edição.
- Conta/matrícula inativa, item de outro aluno, perfis, primeiro acesso e CSRF.
- Validação de descrição, data e tema; escape de texto na tela.
- Duas criações simultâneas com um plano e os dois itens persistidos.
- Renderização Thymeleaf dos sete dias em português, navegação ISO e atalho por perfil.

Resultado dos testes: **50 testes, 0 falhas, 0 erros** na combinação T03/T05/T11,
dos quais 23 são do T11. Os testes de dados comuns usam rollback; o ensaio
concorrente confirma transações independentes e remove somente suas próprias
linhas ao terminar.

O comando `verify` também concluiu o empacotamento do JAR com **BUILD SUCCESS**.
Foi necessário permitir o download dos componentes de empacotamento que ainda
não estavam no cache local do Maven.

Na primeira execução, o teste identificou a representação UTC do instante lido
do PostgreSQL; a visão passou a converter para São Paulo. O teste da tela também
identificou data localizada no redirecionamento; passou a usar ISO explicitamente.
Ambos foram corrigidos e os cenários passaram.

Durante a implementação, T03 recebeu a correção de vigência de edição em
`6104679`. O T11 foi alinhado ao critério e recebeu teste para edição futura,
encerrada e data final inclusiva. A suíte final já contempla essa atualização.

## Limites e próximo passo

A renderização e os fluxos HTTP foram exercitados por MockMvc, com templates
reais e banco PostgreSQL. Não houve ensaio visual manual em celular ou navegador.
O dashboard de T12 e o acompanhamento da turma de T14 continuam fora deste card.
Após T03/T05 entrarem, atualizar a branch, conferir migrações, repetir a validação
na base integrada e fazer o ensaio visual da jornada antes do aceite final.
