# T05 — Revisão e validação com PostgreSQL

Validação por João Lucas, com apoio do Codex, em 28/11/2026, na branch
`feat/t05-manter-temas` da PR #8. Base examinada: `6c9f1c1`, já atualizada com
a main `610ee75` (T03 integrado).

## Conflitos e apontamentos da revisão

O GitHub informou `mergeable=true` e `mergeable_state=clean`: não havia conflito
de merge pendente no início desta revisão. A conciliação de `Seguranca.java` e
`usuario/inicio.html` já tinha sido feita em `6c9f1c1`, preservando as permissões
de T03 e o atalho de temas de T05.

Os dois comentários antigos do Copilot estavam marcados como resolvidos:

- Duplicidade de nome: o risco apontado era a falha transacional virar erro 500.
  Os testes web reais, sem transação externa de teste, confirmaram HTTP 200 com
  a mensagem de duplicidade no cadastro e na edição, mantendo o cadastro anterior.
  Não foi necessário alterar esse tratamento nesta revisão.
- Numeração Flyway: as migrações atuais são V1 (usuário), V2 (tema) e V3
  (edição/vínculos). Não há duas versões V2. Seus arquivos foram preservados.

A última revisão pedia validação em runtime com o PostgreSQL suportado e os
SQL originais. Essa verificação foi executada e ganhou testes reproduzíveis.

## Ambiente e comandos

Java 21.0.12.1, Maven Wrapper 3.10.0, Spring Boot 4.0.9 e PostgreSQL 18.7.
Banco isolado `obmep_t05_test`. O banco de desenvolvimento não foi migrado
por esta revisão. Não houve uso de H2 ou POM alternativo.

```powershell
.\mvnw.cmd -B -ntp "-Dspring.profiles.active=dev" "-Dspring.datasource.url=jdbc:postgresql://localhost:5433/obmep_t05_test" verify
```

A suíte verifica cadastro/edição, autoria, inativação/reativação, unicidade,
perfis, CSRF, troca obrigatória de senha e os fluxos existentes de T03.
Resultado final: **29 testes, 0 falhas, 0 erros; BUILD SUCCESS**, incluindo
empacotamento do JAR. Log local em `target/t05-verify.log` (ignorado pelo Git).
`MigracoesTemasTests` usa schemas exclusivos, SQL originais e verifica:

- Banco novo: aplicação de V1, V2 e V3, com validação Flyway e `timestamptz`.
- Banco que já recebeu V3: detecção de V2 pendente e aplicação pontual fora de
  ordem, preservando um usuário previamente cadastrado. Ao fim, valida novamente
  sem habilitar execução fora de ordem.

## Quem já executou T03 antes de T05

Integrar T03 antes de T05 não cria conflito entre os números, mas um banco que
**já aplicou V3 sem V2** precisa aplicar a V2 pendente. A configuração padrão do
Flyway detecta essa situação e impede a inicialização até que ela seja tratada.

Consulte o histórico antes de iniciar a nova versão:

```powershell
docker compose exec -T db psql -U obmep -d obmep_dev -c "SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank"
```

- Histórico vazio ou apenas V1: execução normal aplica V2 e V3 na ordem.
- Histórico contendo V1, V2 e V3: execução normal; nenhuma intervenção.
- Histórico contendo V1 e V3, sem V2: depois de atualizar o código e gerar o
  JAR desta versão, execute uma vez a inicialização abaixo, com a aplicação
  habitual parada. Ela usa o banco configurado no `.env` e não abre servidor web.

```powershell
java -jar target/plataforma-obmep-0.0.1-SNAPSHOT.jar --spring.profiles.active=dev --spring.main.web-application-type=none --spring.flyway.out-of-order=true
```

Confira que V2 consta como aplicada e retome a execução normal sem essa opção.
Para outros históricos ou checksums divergentes, investigar a divergência antes
de prosseguir. Não renumerar SQL já aplicado, apagar volumes, editar o histórico
manualmente ou usar `repair` como substituto da análise.

A execução fora de ordem foi validada pelo teste automatizado com Flyway e
PostgreSQL. O comando de inicialização acima é o procedimento equivalente para
Java local; não foi aplicado ao banco de desenvolvimento nesta sessão.
