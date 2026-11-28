# T01 — Validação do ambiente

Data: 28/11/2026. Responsável: José Wynder, com apoio do Codex.
Branch: `chore/t01-validar-ambiente`. Base: `ddc5ff5`.

## Objetivo e estado

Validar o ambiente de desenvolvimento com Java local e PostgreSQL no Docker,
e o ambiente de demonstração com aplicação e banco no Compose combinado.
**Validação técnica concluída.** Os dois modos foram executados e o login padrão
foi conferido. A publicação da branch e a abertura da PR aguardam autenticação
GitHub, adiada pelo usuário. A `main` permanece sem alteração.

## Ambiente observado

| Componente | Versão/configuração |
|---|---|
| Windows | Windows 11, build 26200.9974, x64 |
| Java/Javac | Oracle JDK 21.0.9 |
| Maven Wrapper | Apache Maven 3.10.0 |
| Spring Boot | 4.0.9, conforme `pom.xml` |
| Docker Desktop | 4.55.0 |
| Docker CLI | 29.1.3 |
| Docker Engine | 29.1.3, containers Linux |
| Compose | v2.40.3-desktop.1 |
| WSL | 2.6.2.0, kernel 6.6.87.2-1, padrão WSL 2 |
| PostgreSQL | 18.7, imagem oficial `postgres:18` |

Java, Maven Wrapper, Docker Desktop e WSL já estavam disponíveis. Não foi
necessário instalar essas ferramentas. Foi criado `.env` com senha aleatória
local; `git check-ignore .env` confirmou que o arquivo não será versionado.

## Verificações executadas

| Comando/cenário | Resultado |
|---|---|
| `java -version` e `javac -version` | JDK 21.0.9 disponível. |
| `.\mvnw.cmd -version` | Maven 3.10.0 usando JDK 21.0.9. |
| `git ls-remote origin HEAD` | Remoto consultado; HEAD em `ddc5ff5`, igual à base local. |
| `docker compose config --quiet` | Sucesso, código 0. |
| `docker compose -f compose.yaml -f compose.deploy.yaml config --quiet` | Sucesso, código 0. |
| `.\mvnw.cmd -B -DskipTests package` | BUILD SUCCESS; JAR executável gerado. Os testes não foram executados por esse comando. |
| `.\mvnw.cmd -B -ntp "-Dspring.profiles.active=dev" test` antes de subir o banco | 1 teste, 1 erro: conexão recusada em `localhost:5433`. Confirma dependência do banco para `contextLoads`. |
| `docker compose up -d --wait db` | PostgreSQL iniciado, estado `healthy`, exposto em `127.0.0.1:5433`. |
| `docker compose exec -T db psql -U obmep -d obmep_dev -c 'SELECT version();'` | Consulta respondida pelo PostgreSQL 18.7. |
| `.\mvnw.cmd -B -ntp "-Dspring.profiles.active=dev" verify` | BUILD SUCCESS: 1 teste, 0 falhas, 0 erros, 0 ignorados. |
| `java -jar target/plataforma-obmep-0.0.1-SNAPSHOT.jar --spring.profiles.active=dev --server.address=127.0.0.1` | Aplicação inicializada na porta 8080. |
| `GET http://127.0.0.1:8080/login` no modo Java local | HTTP 200, campos de usuário/senha e token CSRF presentes; página também aberta e conferida no navegador. |
| `docker compose -f compose.yaml -f compose.deploy.yaml up -d --build --wait` | Imagem construída, aplicação iniciada e banco saudável. |
| `GET http://127.0.0.1:8080/login` no modo Compose combinado | HTTP 200, formulário com usuário/senha e CSRF; navegador recarregado e login conferido após encerrar o processo Java local. |
| `docker compose -f compose.yaml -f compose.deploy.yaml exec -T app id` | Aplicação roda com UID/GID 10001. O usuário é numérico, sem nome cadastrado na imagem. |
| `docker compose -f compose.yaml -f compose.deploy.yaml exec -T app test -w /app/uploads` | Código 0: diretório gravável pelo usuário do container. Não valida o upload pela interface. |

## Problema de inicialização do Docker

Havia outra conta do Windows com Docker Desktop aberto em uma sessão desconectada.
A tentativa de iniciar nesta conta falhou ao abrir `dockerBackendApiServer` com
"Acesso negado"; a CLI também não conseguia acessar o motor.

Com autorização do usuário, os processos Docker conflitantes foram encerrados
com elevação administrativa, concluída com código 0. Não foram removidos volumes
nem restaurados padrões de fábrica.
O Docker foi iniciado na conta atual, a configuração inicial foi concluída e o
login no Docker foi dispensado. Durante a inicialização houve uma resposta 500
transitória da API; depois o servidor respondeu normalmente e subiu o banco.

## Entrega e retomada

O README agora contém pré-requisitos, configuração de `.env`, testes, comandos
dos dois modos e parada preservando os volumes. Não foi necessário alterar
código Java, dependências ou Compose para cumprir o aceite técnico do T01.

A aplicação e o banco foram deixados em execução pelo Compose combinado, com
login em <http://localhost:8080/login>. Para parar, use o comando do README.
Os logs locais estão em `target/t01-verify.log`, `target/t01-local-app.log` e
`target/t01-compose-build.log`; `target/` é ignorado pelo Git. O log da aplicação
pode conter a senha temporária padrão do Spring e não deve ser publicado.

Próxima etapa de integração: autenticar o GitHub, publicar a branch e abrir PR
para `main`. O merge depende da revisão da equipe. O teste existente cobre apenas
o carregamento do contexto com banco real; não há suíte funcional de negócio ainda.

O login próprio, as contas do projeto e o upload pela interface pertencem a T02
e T06, respectivamente. A presença do login padrão não comprova esses requisitos.
