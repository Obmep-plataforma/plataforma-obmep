# Plataforma OBMEP

Aplicação web de apoio ao treinamento de alunos para o Nível 3 da OBMEP,
desenvolvida em Oficina de Integração 1 da UTFPR de Cornélio Procópio.
A base usa Java 21, Spring Boot, Thymeleaf e PostgreSQL 18. As funcionalidades
de estudo estão em implementação. A plataforma já possui login próprio e troca
obrigatória da senha temporária no primeiro acesso.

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

Abra <http://localhost:8080/login>. Para entrar pela primeira vez, siga o
procedimento de criação do professor abaixo.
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
Monitores e professores podem cadastrar imagens pela tela **Questões**.
Os formatos aceitos, a configuração local e a estratégia de persistência
estão documentados no [guia do acervo de questões](docs/acervo-de-questoes-t06.md).

O Dockerfile compila com `-DskipTests`; a construção da imagem não substitui
o comando de testes do modo de desenvolvimento. O serviço `app` ainda não tem
healthcheck: confirme o login mesmo após o Compose indicar que os serviços iniciaram.

Para parar sem remover dados:

```powershell
docker compose -f compose.yaml -f compose.deploy.yaml stop
```

Não use `down -v` para uma parada comum: esse comando remove os volumes de dados.

## Primeiro acesso do professor

Com o banco em execução, a pessoa responsável pelo ambiente cria o primeiro
professor em um terminal interativo. Se estiver usando o Compose combinado, execute:

```powershell
docker compose -f compose.yaml -f compose.deploy.yaml exec app java -jar /app/app.jar --criar-professor
```

Se estiver usando Java no Windows, execute na pasta do projeto:

```powershell
.\mvnw.cmd -B -ntp "-Dspring.profiles.active=dev" verify
java -jar target/plataforma-obmep-0.0.1-SNAPSHOT.jar --spring.profiles.active=dev --criar-professor
```

Informe o login e o nome. O comando cria o professor, exibe a senha temporária
uma vez no terminal e encerra. Entregue a senha diretamente ao professor.
Se já houver um professor no banco, o comando recusa outro cadastro.

Em <http://localhost:8080/login>, entre com a credencial temporária, escolha
uma nova senha e entre novamente para acessar a conta. A senha fica armazenada
com BCrypt.

## Redefinir a senha de um aluno ou monitor

O professor pode redefinir a senha de alunos e monitores ativos. O monitor pode
redefinir a senha de um aluno quando os dois têm vínculo vigente com a mesma
edição vigente.

1. Para um aluno, abra **Alunos**, edite o cadastro e, em **Senha de acesso**,
   selecione **Redefinir senha**. Em **Monitores**, siga os mesmos passos.
2. Confira o nome e o login exibidos e entregue a senha temporária pessoalmente
   ao titular. A tela mostra a credencial uma vez. Uma nova redefinição
   substitui a temporária anterior.
3. O titular entra com a senha temporária, escolhe uma nova senha e faz login
   novamente. A redefinição também encerra as sessões anteriores no próximo acesso.

## Configurar o diagnóstico inicial

1. Entre como professor ou monitor e abra **Diagnóstico** no menu principal.
2. Escolha uma questão-amostra do acervo para cada tema que será avaliado. Use
   **Cadastrar questão** ao lado do tema se precisar adicionar uma questão.
3. Selecione a questão e clique em **Salvar amostra**. A configuração vale para
   todas as edições. No primeiro acesso de cada edição, o aluno com matrícula
   vigente recebe o diagnóstico com os temas que têm uma amostra disponível.

## Contribuição e evidências

A validação de T05 com PostgreSQL e o procedimento para bancos que já aplicaram
V3 antes de V2 estão em [Revisão e validação de temas — T05](docs/validacao-temas-t05.md).

O [guia de validação do T11](docs/validacao-plano-semanal-t11.md) descreve
o plano semanal do aluno, a migração V4 e os testes.

O [guia de validação do T08](docs/validacao-simulado-t08.md) descreve o
simulado pessoal do aluno, a regra de acervo insuficiente (Q07), a migração V08
e os testes.

O [guia de validação do T09](docs/validacao-resolucao-t09.md) descreve a
resolução do simulado, a gravação das respostas, a migração V09 e os testes.

O [guia de validação do T10](docs/validacao-resultado-t10.md) descreve a
finalização do simulado, o resultado com acertos por tema, refazer e os testes.

O [guia de validação do T12](docs/validacao-painel-aluno-t12.md) descreve o
painel inicial do aluno e a conferência da jornada no navegador.

O [guia de validação do T13](docs/validacao-diagnostico-t13.md) descreve o
diagnóstico inicial por edição, as três respostas, a permanência dos temas
pulados como pendentes e a conferência completa no banco e no navegador.

O [guia de validação do T14](docs/validacao-acompanhamento-t14.md) descreve o
acompanhamento da turma pela equipe, as edições que cada perfil vê, o cálculo
do plano da semana e das atividades realizadas, a medição de carregamento
(RNF09) e os testes.

O [guia de validação do T16](docs/validacao-historico-desempenho-t16.md) descreve
o histórico do aluno, o desempenho por tema, os acertos da turma e os testes.

O [guia de validação do T25](docs/validacao-conquistas-t25.md) descreve as
conquistas exibidas em **Minha conta**, suas regras e a verificação no navegador.

O fluxo é branch por tarefa, validação local, commit e PR para `main`.
Registre o comportamento verificado e as pendências na descrição da PR.
A evidência do primeiro card está em [Validação do ambiente — T01](docs/validacao-ambiente-t01.md).
