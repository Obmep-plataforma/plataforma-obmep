# T15 — Validação da jornada essencial

## Preparação do ensaio

Use uma instância isolada, com banco e pasta de uploads próprios. Registre o
commit, a versão do navegador, o dispositivo, a largura da tela e a condição
de rede. Use apenas contas fictícias.

- Use o procedimento de [primeiro acesso do professor](../README.md#primeiro-acesso-do-professor).
  Crie duas edições, uma vigente e outra encerrada. Neste ensaio, use 2026 e 2025
  respectivamente.
- Cadastre um monitor com vínculo apenas na edição vigente. Ele prepara o
  acervo, cadastra o aluno da jornada e outro aluno que ficará sem planejamento.
  O professor cadastra um terceiro aluno apenas na edição encerrada.
- Prepare dois temas ativos, com uma questão de amostra em cada um. Use imagens
  legíveis nos tamanhos de tela exercitados. Reserve uma questão com gabarito A
  para o simulado de uma questão e seja capaz de selecioná-la pelo tema.

Entregue as senhas temporárias de forma privada e confirme a troca no primeiro
acesso. Registre falhas e desvios com o perfil, o passo, o esperado e o
observado. O registro de evidências dispensa credenciais e dados pessoais.

## Roteiro de ponta a ponta

| Passo | Ação | Resultado esperado |
| --- | --- | --- |
| 1 · Professor | Criar as duas edições. Cadastrar o monitor com vínculo apenas na edição vigente. Cadastrar um aluno na outra edição. | O monitor entra após a troca de senha e só vê a edição a que está vinculado. |
| 2 · Monitor | Cadastrar os alunos da edição vigente. Criar temas, cadastrar questões com imagem, configurar as amostras em **Diagnóstico** e localizar uma questão usando os filtros do acervo. | A amostra abre com imagem legível. Tema, nível, ano e fase batem com o cadastro. |
| 3 · Aluno | Trocar a senha e entrar. Pular um tema, voltar, responder os dois temas e concluir. | O primeiro acesso abre o diagnóstico. O tema pulado permanece pendente. A devolutiva diferencia os níveis de familiaridade e sugere o que estudar. |
| 4 · Aluno | Abrir **Plano semanal** pelo menu. Criar um item vinculado a tema e uma anotação livre na semana atual. Concluir um dos itens e recarregar. | O plano mantém 1 de 2 itens concluídos e o item restante aparece como pendente. |
| 5 · Aluno | Gerar um simulado com a questão de gabarito A. Marcar outra opção, voltar à questão, trocar para A, recarregar e finalizar. | A resposta salva reaparece. A correção mostra 1 de 1 no total e no tema. |
| 6 · Monitor | Editar a questão usada, trocar o gabarito para B e retirar a revisão do acervo. Conferir o resultado anterior como aluno. | O acervo distingue as versões. A retirada impede nova seleção e o resultado anterior mantém o acerto. |
| 7 · Monitor e professor | Abrir **Acompanhamento** e comparar os indicadores. Tentar abrir a outra edição como monitor e acessar o acompanhamento como aluno. | O aluno da jornada aparece com 50% e uma atividade realizada. O aluno sem itens aparece com **Sem planejamento**. O professor pode consultar as duas edições e os acessos fora do perfil ou vínculo são recusados. |

## Verificações transversais

| Requisito | Como verificar |
| --- | --- |
| RNF01 | Pedir a um aluno da extensão que encontre a próxima ação no diagnóstico, no plano e no resultado. Anotar onde precisou de ajuda e quais termos geraram dúvida. |
| RNF02 e RNF05 | Partir do início e acessar plano, diagnóstico, simulados e materiais disponíveis pelo navegador, sem instalação no dispositivo do aluno. |
| RNF07 e RNF14 | Nos modos claro e escuro, conferir as telas da jornada em janela estreita e larga. Em celular, verificar a leitura da imagem, o toque nas alternativas e a conclusão do item semanal. Conferir navegação, foco e mensagens. |
| RNF08 | Anotar navegador, versão e cenários executados. Para cobertura integral, repetir a jornada nas duas versões mais recentes de Chrome, Firefox e Edge. Registrar as combinações pendentes. |
| RNF09 | Medir a abertura do acervo e do acompanhamento com volume e condição de rede registrados. Combinar com a extensão o cenário móvel representativo e o critério de aceite. |
| RNF16 | Conferir rótulos, mensagens de validação e estados vazios em português do Brasil durante o roteiro. |

## Ensaio técnico de 30/11/2026

O ensaio executou a revisão `e4f2d6c` em Windows, com Java 21.0.12.1,
Maven 3.10.0, Spring Boot 4.0.9 e PostgreSQL 18.7 em Docker, com ordenação
ICU `pt-BR`. Os testes e a jornada usaram bancos separados. Em banco vazio,
o Flyway aplicou as 13 migrações disponíveis até V13. O `mvn verify`
concluiu com 300 testes, zero falhas, erros ou testes pulados, e gerou o JAR.

| Cenário | Resultado observado |
| --- | --- |
| Acesso e cadastros | Professor, monitor e aluno trocaram a senha temporária pela interface HTTP e a senha anterior foi recusada. O professor criou as edições e o monitor cadastrou os alunos na edição vinculada. |
| Questões e diagnóstico | O monitor cadastrou duas questões com a mesma imagem PNG de ensaio, filtrou por tema, nível e ano e configurou as amostras. No primeiro acesso, o aluno abriu o diagnóstico, pulou um tema, respondeu os dois e recebeu recomendações de dificuldade por tema. |
| Plano e simulado | Um dos dois itens permaneceu concluído após recarregar. A alternativa B foi salva, substituída por A e conferida antes da entrega. O resultado mostrou 1 de 1 no total e em Aritmética. O navegador abriu também uma nova tentativa, marcou uma alternativa por teclado e confirmou a gravação. |
| Revisão e reinício | A edição do gabarito da questão utilizada criou uma revisão separada. Após retirá-la, a consulta padrão deixou de exibi-la e a geração de outro simulado para o mesmo tema informou que não havia questões. Após reiniciar o JAR, a imagem original, o diagnóstico, o plano, a pontuação anterior e os indicadores continuaram acessíveis. |
| Turma e permissões | Professor e monitor viram 1 de 2 itens concluídos e uma atividade realizada para o aluno da jornada. O colega sem itens apareceu com **Sem planejamento**. O professor consultou a outra edição, cujo acesso retornou HTTP 403 para o monitor. O acompanhamento retornou HTTP 403 para o aluno. |

No navegador integrado do Codex, identificado pelo cabeçalho HTTP como
`Chrome/158.0.0.0`, a devolutiva do diagnóstico, o plano, a geração e a
resolução do simulado, o resultado, o acervo e o acompanhamento foram
conferidos com janelas de 360 e 1.366 px, em claro e escuro. Nessas telas,
o documento permaneceu sem rolagem horizontal. A troca de aparência por
teclado e os atalhos do aluno para diagnóstico, simulados e materiais
funcionaram. Os rótulos e estados observados estavam em português do Brasil.

Em localhost, após abrir as telas, cinco GETs completos levaram 9–13 ms
no acervo (uma questão ativa) e 9–34 ms no acompanhamento (dois alunos da
edição). Esses valores descrevem o ensaio local. Para RNF09, falta medir
com a rede e o volume representativos acordados com a extensão.

Para fechar o card, falta executar o roteiro com participantes da extensão
e registrar o aceite. Ainda estão pendentes a observação de alunos para
RNF01, o ensaio por toque em um aparelho real para RNF07, a matriz de
navegadores para RNF08 e a revisão de todas as telas e mensagens para
RNF14/RNF16.

## Registro da sessão com a extensão

Anote data, versão, ambiente e perfis presentes. Registre para cada passo o
resultado observado, as coberturas pendentes e eventuais correções acordadas.
Registre quem deu o aceite do escopo essencial conforme Q01 e quais pontos
serão reavaliados antes da apresentação.
