# T19 — Materiais de apoio

## Publicação e consulta

- Monitor e professor acessam **Materiais** pelo menu. Na gestão, podem
  publicar um link HTTP(S) ou um PDF de até 8 MiB, informar título, acrescentar
  uma descrição e selecionar um ou mais temas ativos.
- O catálogo é compartilhado entre edições. O aluno acessa **Materiais** pelo
  menu, filtra por tema e pode abrir o link ou baixar o PDF.
- A equipe pode inativar e reativar o material. Um PDF inativo continua
  disponível na gestão. O aluno só consulta e baixa materiais ativos.
- Temas inativados conservam os vínculos existentes. Novas publicações exigem
  pelo menos um tema ativo. Essa é a regra adotada para RF25/RF26 nesta entrega.

## Banco e arquivos

A migração `V10__criar_materiais.sql` cria as tabelas `material` e
`material_tema` e reaproveita `arquivo` para os metadados de PDFs. Cada PDF
é gravado sob uma chave relativa em `materiais/` dentro de
`obmep.armazenamento.raiz`. Em Compose, a raiz está no volume de
`/app/uploads`. Ao desfazer a transação, o serviço remove o PDF correspondente.

A T09 usa `V09__criar_tentativa_e_resposta.sql`. Aplique V09 antes de V10
nos ambientes que receberão os dois cards, para respeitar a ordem do Flyway.

## Validação em 29/11/2026

- `d69f10c` entregou os links e passou em 16 testes focados de publicação,
  filtro, estado e permissões.
- `362fcb9` entregou os PDFs e passou em 30 testes focados. Os casos incluem
  download autenticado, arquivo inválido ou grande, falha de gravação e
  compensação do arquivo após rollback.
- `476dea3` integrou o menu e os controles móveis. O
  `mvnw.cmd -o -B -ntp verify` passou em **148 testes** e empacotou o JAR
  em uma pasta de build limpa. Ambiente Java 21.0.9, Spring Boot 4.0.9 e
  PostgreSQL 15.19 isolado com ordenação ICU `pt-BR`.
- A combinação com a T09 em `7fb9cf9` foi simulada sem conflitos em uma
  pasta separada. A suíte conjunta passou em **186 testes**. O Flyway
  aplicou V09 e V10 nessa ordem e o Hibernate validou o esquema.
- Em uma prévia local com Chrome, preservei os dados ao atualizar um banco
  de V08 para V10. Publiquei um link e um PDF como monitor e conferi menu,
  filtro e download como aluno. Após reiniciar, os dois materiais
  continuaram disponíveis e o PDF baixado manteve o SHA-256 do original.
- No Chrome, conferi o catálogo a 320, 360 e 1.366 px em claro e escuro.
  A gestão e o formulário também foram exercitados em larguras de celular
  e desktop. O layout coube na largura disponível e os controles exercitados
  tiveram pelo menos 44 px de altura.
