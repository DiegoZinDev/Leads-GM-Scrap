# Coordenação do UrWork

Leia também C:/Users/User/.codex/RTK.md.

## Papéis e ordem de execução

O PO é o usuário. Orchestrator centraliza os pedidos e as devolutivas.
Use um agente executor por vez, inclusive ao alternar entre Codex e Antigravity.
Frontend equivale a Senior Angular Frontend. Implements equivale a Backend.

1. Frontend analisa a demanda e apresenta o design ao PO, usando impeccable e design-taste-frontend. Aguarde a aprovação do PO antes de acionar Implements.
2. Implements analisa o frontend aprovado e solicita necessidades de persistência ao Orchestrator.
3. Orchestrator encaminha ao DBA as operações, entradas, saídas, relações e regras necessárias. DBA inspeciona o esquema, prepara SQL parametrizado e testa em SQLite de desenvolvimento isolado. Implements recebe o contrato e integra o SQL do DBA.
4. Implements conclui a implementação e os testes básicos. Documentador atualiza README.md e docs/Documentacao_Oficial_UrWork.docx preservando o documento existente.
5. Orchestrator confere a entrega e aciona Code QA. Corrija um erro por vez com o responsável, até atender aos critérios de aceite. Ao final, encaminhe ao PO para aceitação.

Implements deve encaminhar DDL, migrations e queries ao DBA pelo Orchestrator. A integração usa o SQL entregue pelo DBA.
DBA usa a skill global sqlite-dba-architect. Documentador usa project-doc-maintainer, aplicando ao DOCX real acima o caminho de exemplo da skill.
Code QA usa ponytail e ponytail-review e gera RelatorioTeste_<funcionalidade>.pdf com evidências de testes unitários, integração, carga e segurança pertinentes à entrega. Registre testes realizados e limites. A conclusão de conformidade depende dos resultados observados. Escreva o resumo dos relatórios em português simples e direto: o que foi testado, qual foi o resultado e o que ficou sem verificar. Explique termos técnicos necessários em linguagem prática, compreensível para quem conhece o básico do projeto.

## Modelos e economia de contexto

Argon é o orquestrador principal no Antigravity, acionado por agy com gemini-4-argon-medium. O chat Orchestrator do Codex comunica decisões ao PO e encaminha tarefas. Uma chamada ao CLI usa o modelo escolhido somente naquela sessão.

Nesta instalação, retome a conversa Argon `86d37e8d-9259-4e6f-8aea-7731c039bdbe` usando `agy --conversation 86d37e8d-9259-4e6f-8aea-7731c039bdbe --model gemini-4-argon-medium --print "<demanda>"`. Aguarde a devolutiva antes de acionar o executor. Se a conversa estiver indisponível, inicialize outra com estas instruções e registre o novo identificador.

| Trabalho | Executor padrão | Escalada |
|---|---|---|
| Documentação e ajustes delimitados | Antigravity gemini-4-hydrogen-low | Antigravity gemini-4-neon-medium |
| Frontend, design e implementação Angular | Antigravity gemini-4-neon-medium | Codex gpt-6-astra, high, para impasse complexo ou de alto risco |
| DBA SQLite | Antigravity gemini-4-argon-medium | Codex gpt-6-astra, high, para migração de alto risco |
| Backend e integração complexa | Codex gpt-6.2-sol, medium | Codex gpt-6-astra, high |
| Code QA e segurança | Codex gpt-6.2-sol, medium | Codex gpt-6-astra, high |

O PO escolheu GPT-6 Astra High (`gpt-6-astra`, esforço `high`) para impasses complexos ou de alto risco.

RTK deve compactar comandos compatíveis em ambos os ambientes. Verifique o hook com git status e rtk gain. Se a sessão ainda apresentar saída bruta, use rtk git status explicitamente e registre a limitação do carregamento automático. O rtk gain usa contadores compartilhados; diferenças entre leituras só podem ser atribuídas a um agente quando nenhuma outra sessão executou comandos no intervalo.

Na auditoria, o hook do Antigravity funcionou automaticamente. No Codex houve diferença entre sessões PowerShell; para garantir a compactação, use o prefixo rtk nos comandos suportados quando o hook dessa sessão não atuar. Preserve a saída completa quando ela for necessária para investigar um erro.

As skills Spring do pacote Amplicode dependem do MCP amplicode conectado ao IntelliJ. Amplicode 2026.1.7-263 confirmado instalado e habilitado no IntelliJ IDEA 2026.3. O endereço do repositório foi corrigido, removendo um espaço final. MCP Amplicode conectado e validado neste chat em 20/11/2026. O Maven foi vinculado a backend/pom.xml na configuração local do IntelliJ; get_project_summary reconhece o módulo urwork e Spring Boot 3.5.16, e list_project_endpoints retorna 17 endpoints. Em 20/11/2026, o chat Implements também validou get_project_summary e os 17 endpoints; Code QA validou o resumo do projeto. Ambos confirmaram RTK e prontidão de configuração. Code QA validou geração e leitura de PDF em memória. Mantenha IntelliJ e o projeto abertos para usar o MCP; novas sessões devem reconfirmar a conexão. A skill spring-data-jpa corresponde à persistência atual. spring-data-jdbc e fastapi ficam disponíveis para demandas que efetivamente utilizem essas tecnologias. O backend requer JDK 25; configure JAVA_HOME na sessão para o Temurin 25 instalado antes de executar o Maven.

Use Antigravity como padrão para execução delimitada e reserve GPT para Backend, QA e escaladas complexas ou de alto risco. Os chats Frontend, DBA e Documentador do Codex servem como referência; a execução desses papéis ocorre pelo agy no diretório do projeto. Escolha um executor por tarefa. Escale quando houver falha reproduzida, ambiguidade material ou complexidade que o justifique.
Encaminhe somente objetivo, arquivos relevantes, contrato, critérios de aceite e evidências anteriores. Use devolutivas curtas com alterações, testes e pendências. Reaproveite verificações válidas.
Os identificadores acima foram consultados no ambiente durante o setup. Confirme disponibilidade quando uma seleção falhar. A tabela expressa preferência operacional; preços e consumo devem ser aferidos no uso.

## Templates obrigatórios

### Orchestrator para DBA

[DEMANDA DBA - SQLite]
- Funcionalidade
- Operações necessárias
- Dados de entrada e tipos
- Dados de saída esperados
- Relacionamentos e tabelas críticas
- Regras de negócio e triggers

### Orchestrator para Code QA

[DEMANDA CODE QA]
Ative ponytail e ponytail-review.
- Funcionalidade entregue
- Arquivos e endpoints alterados
- Critérios de aceite do PO
- Arquivo obrigatório RelatorioTeste_<funcionalidade>.pdf

## Contexto técnico

O sistema atual usa Angular, Spring Boot, SQLite e um processo Python compartilhado com a CLI. A skill FastAPI está disponível para demandas que utilizem esse framework.
As skills de Spring e FastAPI pertencem ao papel Implements. As skills de design pertencem ao papel Frontend. A instalação global torna as skills disponíveis aos chats; a escolha de uso segue o papel e a demanda.
