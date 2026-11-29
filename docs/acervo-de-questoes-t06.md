# T06 — Cadastro e consulta de questões com imagem

O card atende RF05, RF08, RNF03, RNF09, RNF10 e RNF15. Em **Questões**,
professores e monitores podem cadastrar e consultar questões, filtrar por tema,
ano, nível da prova e dificuldade e abrir o enunciado em tamanho maior.

O cadastro aceita questões objetivas da primeira fase, com gabarito A–E e pelo
menos um tema ativo. O nível da prova é independente da dificuldade e inicia
em 3, foco da extensão. Ano e fase aparecem na lista e no detalhe. A consulta
carrega 20 resultados por página e só carrega a imagem no detalhe.

## Onde as imagens ficam

| Execução | Destino dos arquivos |
| --- | --- |
| Docker Compose | Volume `obmep_uploads`, montado em `/app/uploads` |
| Java local | `./uploads`, relativo à pasta de execução, ignorado pelo Git |

A raiz pode ser configurada por `OBMEP_ARMAZENAMENTO_RAIZ`. A aplicação gera
uma chave como `questoes/<uuid>.png` dentro da raiz. O PostgreSQL guarda a
chave relativa, o nome original, o tipo da imagem, o tamanho gravado, a data
de envio e o vínculo com a questão. Fazer backup e restaurar o banco e o
volume de uploads juntos. O mesmo volume pode ser reutilizado na VM do piloto.

São aceitos PNG e JPEG de até 8 MiB. O servidor confere o formato pelo
conteúdo, limita as dimensões a 8.192 px por lado e a 16 milhões de pixels,
recodifica a imagem e reduz o maior lado para 3.200 px quando necessário.
Para preservar a leitura, confira no detalhe se os textos, as figuras e as
alternativas ficam legíveis ao ampliar. A interface libera a imagem e o
gabarito apenas para os responsáveis pelo acervo.

## Migração e falhas

A V5 cria `arquivo`, `questao` e `questao_tema`. A combinação de ano, fase,
nível, número e versão é única. A versão inicial é 1. Edição com histórico fica
em T07. A escolha da amostra para o diagnóstico depende da regra Q03.

O arquivo é publicado depois da gravação completa em um temporário no mesmo
diretório. Falhas ao gravar abortam o cadastro. Se o PostgreSQL desfizer o
cadastro após a gravação, a aplicação remove a imagem recém-gravada. Uma
interrupção abrupta entre a gravação do arquivo e o commit do banco pode
deixar um arquivo órfão. Se a imagem de um cadastro estiver indisponível, o
detalhe informa o problema e o endereço da imagem retorna HTTP 404.

## Verificação

Com o banco saudável e o perfil `dev`, execute:

```powershell
.\mvnw.cmd -B -ntp "-Dspring.profiles.active=dev" "-Dspring.datasource.url=jdbc:postgresql://localhost:5433/obmep_t06_test" verify
```

Use um banco separado `obmep_t06_test` para a suíte. Os testes de imagens
usam diretórios temporários. Eles cobrem gravação, leitura, otimização,
formato inválido, tamanho e dimensões. Os testes com PostgreSQL cobrem
cadastro com dois temas, filtros combinados, permissões e CSRF, origem e
ampliação no detalhe, tema inativo, rollback na duplicidade e imagem ausente.

No Compose, após cadastrar uma questão e abrir a imagem pelo detalhe,
recrie apenas a aplicação e abra o mesmo detalhe. O registro e a imagem
devem continuar visíveis. O volume do banco e o de uploads precisam
permanecer disponíveis durante a recriação.

Em 29/11/2026, a suíte aprovou 63 testes no PostgreSQL 18 e gerou o JAR.
Em um projeto Compose isolado, as migrações V1–V5 foram aplicadas e o
cadastro com PNG, os filtros e a abertura da imagem passaram via HTTP.
O envio acima de 8 MiB retornou HTTP 413. Depois de recriar o contêiner
da aplicação, a imagem manteve o mesmo SHA-256 e a questão permaneceu
disponível. A legibilidade com uma amostra da extensão em celular fica
para a validação com a equipe.
