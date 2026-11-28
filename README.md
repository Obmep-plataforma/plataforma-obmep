# Plataforma OBMEP

Aplicação web de apoio ao treinamento de alunos para o Nível 3 da OBMEP,
desenvolvida em Oficina de Integração 1 da UTFPR de Cornélio Procópio.
A base usa Java 21, Spring Boot, Thymeleaf e PostgreSQL 18. As funcionalidades
de negócio ainda estão em implementação; o login atual é o padrão do Spring Security.

## Pré-requisitos

- JDK 21, com `JAVA_HOME` apontando para o JDK.
- Docker Desktop iniciado com containers Linux e backend WSL 2 no Windows.
- Git e acesso à internet na primeira execução para baixar dependências e imagens.

O Maven é fornecido pelo Wrapper (`mvnw.cmd` no Windows e `./mvnw` no Linux/macOS).
Não é necessário instalar Maven separadamente. Uma conta Docker não é necessária
para estes containers públicos, salvo exigência da organização ou limites do registro.

No PowerShell, execute os comandos abaixo a partir da raiz deste repositório.

```powershell
java -version
.\mvnw.cmd -version
docker version
docker compose version
```

`docker version` precisa mostrar **Client e Server**. Se outra conta do Windows
estiver executando Docker Desktop, encerre o Docker naquela sessão antes de
iniciá-lo nesta conta. Não restaure os padrões de fábrica para resolver esse conflito.

## Configuração local

Crie `.env` a partir de `.env.example` e substitua `POSTGRES_PASSWORD` por uma
senha local. O arquivo `.env` é ignorado pelo Git; não inclua credenciais em commits.
Se `.env` já existir, preserve sua configuração.

```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
```

O banco usa `obmep_dev`, usuário `obmep` e porta local `5433`. A senha é aplicada
na criação inicial do volume PostgreSQL. Alterar somente `.env` não troca a senha
de um banco já inicializado.

## Desenvolvimento: Java no Windows e banco no Docker

```powershell
docker compose config --quiet
docker compose up -d --wait db
.\mvnw.cmd -B -ntp "-Dspring.profiles.active=dev" test
.\mvnw.cmd "-Dspring-boot.run.profiles=dev" spring-boot:run
```

Abra <http://localhost:8080/login>. A tela de login padrão confirma a inicialização
da aplicação. As contas e permissões próprias do projeto serão implementadas em T02.
O perfil `dev` importa `.env` e acessa o PostgreSQL em `localhost:5433`.

Para encerrar, use `Ctrl+C` no terminal da aplicação e `docker compose stop db`.

## Demonstração: aplicação e banco no Docker

Encerre antes a aplicação Java local para liberar a porta 8080.

```powershell
docker compose -f compose.yaml -f compose.deploy.yaml config --quiet
docker compose -f compose.yaml -f compose.deploy.yaml up -d --build --wait
docker compose -f compose.yaml -f compose.deploy.yaml ps
```

Abra <http://localhost:8080/login>. A aplicação acessa `db:5432` dentro da rede
do Compose. O banco e os arquivos de `/app/uploads` usam volumes persistentes.
O serviço de upload pela interface ainda será implementado em T06.

O Dockerfile compila com `-DskipTests`; a construção da imagem não substitui
o comando de testes do modo de desenvolvimento. O serviço `app` ainda não tem
healthcheck: confirme o login mesmo após o Compose indicar que os serviços iniciaram.

Para parar sem remover dados:

```powershell
docker compose -f compose.yaml -f compose.deploy.yaml stop
```

Não use `down -v` para uma parada comum: esse comando remove os volumes de dados.

## Contribuição e evidências

O fluxo é branch por tarefa, validação local, commit e PR para `main`.
Registre o comportamento verificado e as pendências na descrição da PR.
A evidência do primeiro card está em [Validação do ambiente — T01](docs/validacao-ambiente-t01.md).

