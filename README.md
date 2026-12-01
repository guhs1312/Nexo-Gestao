# Nexo Gestão

Aplicação Spring Boot para gestão local de clientes, vendas, equipamentos, ordens de serviço, estoque e caixa. O servidor web escuta somente em `127.0.0.1` por padrão; não há sincronização entre dispositivos nem configuração de nuvem.

## Requisitos

- Windows com Java 25 instalado e disponível no `PATH`.
- PostgreSQL local (recomenda-se uma versão ainda suportada pelo projeto e pelo instalador oficial).
- O wrapper Maven incluído no projeto.

## Instalar e iniciar PostgreSQL no Windows

1. Instale o PostgreSQL pelo [instalador oficial para Windows](https://www.postgresql.org/download/windows/) e mantenha o serviço local habilitado.
2. No SQL Shell (`psql`), consulte os caminhos dos arquivos de configuração:

```sql
SHOW config_file;
SHOW hba_file;
```

Edite `postgresql.conf` para usar `listen_addresses = 'localhost'` e `password_encryption = 'scram-sha-256'`. Em `pg_hba.conf`, permita a administração local (por exemplo, `host all postgres 127.0.0.1/32 scram-sha-256`) e o papel da aplicação (`host nexo_gestao nexo_app 127.0.0.1/32 scram-sha-256`); replique com `::1/128` se usar IPv6. Todas as regras devem ser restritas a loopback; não adicione regras para sub-redes ou `0.0.0.0/0`. Reinicie o serviço depois de alterar esses arquivos.
   Para iniciar um serviço já instalado, liste-o e inicie o serviço correspondente à versão instalada:

```powershell
Get-Service *postgres*
Start-Service -Name "postgresql-x64-<versão>"
```

Substitua `<versão>` pelo nome exibido por `Get-Service`.
3. Abra o SQL Shell (`psql`) como administrador do PostgreSQL e crie um papel exclusivo para a aplicação. O nome abaixo é apenas uma sugestão; escolha o usuário e a senha localmente:

```sql
CREATE ROLE nexo_app LOGIN;
\password nexo_app
CREATE DATABASE nexo_gestao;
\connect nexo_gestao
CREATE SCHEMA nexo AUTHORIZATION nexo_app;
GRANT CONNECT ON DATABASE nexo_gestao TO nexo_app;
```

`\password` solicita a senha de forma interativa e não a coloca no histórico SQL. O papel da aplicação não precisa de `SUPERUSER`, `CREATEDB` ou acesso de rede. Ele é dono apenas do schema `nexo`, onde o Flyway cria e atualiza as tabelas. Não use a conta administrativa do PostgreSQL na aplicação.

## Configurar credenciais e executar

O arquivo `.env.example` contém apenas nomes e valores locais de exemplo, sem senha. O Spring Boot não carrega esse arquivo automaticamente: configure as variáveis de ambiente no Windows ou no terminal antes de iniciar. No PowerShell, por exemplo:

```powershell
$env:DB_URL = "jdbc:postgresql://localhost:5432/nexo_gestao?sslmode=prefer&currentSchema=nexo"
$env:DB_USER = "nexo_app"
$secure = Read-Host "Senha PostgreSQL" -AsSecureString
$ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
try {
    $env:DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)
} finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr)
}
$env:SERVER_ADDRESS = "127.0.0.1"
$env:SERVER_PORT = "8080"
.\mvnw.cmd spring-boot:run
```

Depois, abra <http://localhost:8080>. `DB_URL`, `DB_USER`, `DB_PASSWORD`, `SERVER_ADDRESS` e `SERVER_PORT` podem ser substituídos por variáveis de ambiente. O endereço JDBC padrão usa a porta PostgreSQL `5432`, `localhost`, schema `nexo` e `sslmode=prefer`.

O servidor HTTP fica limitado a loopback (`127.0.0.1`) por padrão. Não altere `SERVER_ADDRESS` para `0.0.0.0` ou para um endereço de rede para este protótipo. O PostgreSQL também deve aceitar conexões somente locais. Não é necessário CORS porque a interface e a API são servidas pela mesma origem.

## Dados antigos do navegador

O armazenamento anterior não é apagado, migrado nem substituído automaticamente. A versão nova lê e grava os dados de negócio apenas pela API PostgreSQL; os dados legados permanecem no perfil do navegador em que foram criados:

- `localStorage`: `nexo-gestao-clientes`, `nexo-gestao-venda-rascunho`, `nexo-gestao-vendas-finalizadas` e `nexo-gestao-venda-atual-id`.
- IndexedDB `nexo-gestao-equipamentos`: equipamentos, anexos, ordens de serviço e metadados.
- IndexedDB `nexo-gestao-estoque`: produtos, fornecedores, movimentações, reservas e dados legados de OS.

Não limpe o armazenamento do navegador, não remova o perfil e não desinstale o navegador antes de decidir como preservar esses registros. A importação não está automatizada nesta entrega; os formatos antigos têm relações entre entidades, anexos binários e histórico de estoque, por isso uma conversão incompleta poderia perder rastreabilidade. Para já, mantenha o perfil antigo como cópia e use o PostgreSQL para novos registros. Uma importação futura deverá ser explícita, confirmada pelo usuário e idempotente.

## Migrações e esquema

As alterações do banco são versionadas em `src/main/resources/db/migration`. Flyway aplica as migrações na inicialização. O Hibernate está em `ddl-auto=validate`: valida o esquema, mas não o cria nem altera.

Relações persistidas: um cliente pode ter vários equipamentos; cada equipamento cria uma OS, que mantém também um retrato dos dados do cliente/equipamento para preservar o histórico. OS contém itens e reservas; reserva pertence a uma OS e a um produto. Produto pode apontar para fornecedor; movimentação aponta para produto e, quando aplicável, para fornecedor, OS, reserva ou venda. Itens da venda podem apontar para produto e para a movimentação de saída correspondente. O Caixa mantém lançamentos rastreáveis de vendas finalizadas, OS concluídas, compras de estoque explicitamente marcadas como pagas, movimentações avulsas e estornos de vendas canceladas. O custo de estoque e o consumo de materiais não são tratados como pagamento por si só. A migração do Caixa aproveita vendas e OS concluídas já registradas quando há data, forma de pagamento e valor válidos; compras antigas não são inferidas porque o histórico não informa se foram pagas. Datas e horas digitadas no Caixa são interpretadas no fuso `America/Sao_Paulo` e persistidas como `Instant`, como os demais registros. A tela atual não associa uma venda a um cliente, então não foi criada essa relação nem um campo de cliente que a interface não oferece.

## Caixa e Gestão

O Caixa separa valores **recebidos/pagos** (`SETTLED`), **pendentes** (`PENDING`), **a confirmar** (`TO_CONFIRM`) e **cancelados** (`CANCELED`). Somente valores liquidados compõem o saldo realizado. Uma venda ou OS finalizada solicita a situação do pagamento; se ficar pendente, também exige uma previsão. Registros históricos sem confirmação de liquidação ficam “A confirmar” para reconciliação no Caixa, sem presumir que o dinheiro entrou ou saiu. Cancelar uma venda liquidada mantém o lançamento original e cria um estorno rastreável a confirmar.

Na entrada de estoque, selecione se houve uma compra. Para compra paga, informe o valor efetivamente pago, meio e data; para compra pendente, informe valor, meio e vencimento. Sem compra financeira confirmada, o movimento de estoque não cria despesa. Custos de material consumido não criam uma segunda saída no Caixa.

A página Gestão compara períodos equivalentes e apresenta receita registrada em vendas e OS, caixa realizado, valores pendentes/a confirmar, despesas por categoria, meios de pagamento e tendências. O custo e a margem exibidos são estimativas de peças com custo histórico conhecido; não representam lucro líquido e não incluem mão de obra como custo, taxas, impostos nem despesas que não tenham sido registradas. Itens de venda sem classificação ou custo histórico suficiente são mostrados separadamente para evitar inferências.

## Backup e restauração

Os backups podem conter dados pessoais de clientes e anexos. Guarde-os em local protegido, fora do repositório, e controle quem pode acessá-los.

Para criar um backup em formato customizado no PowerShell (o utilitário `pg_dump` vem com o PostgreSQL):

```powershell
pg_dump -h 127.0.0.1 -p 5432 -U nexo_app -Fc -n nexo -f "$env:USERPROFILE\Documents\nexo-backup.dump" nexo_gestao
```

O `pg_dump` solicitará a senha. Para restaurar em um banco vazio, crie apenas o banco como administrador PostgreSQL; em seguida, conceda temporariamente permissão para criar o schema, restaure e revogue essa permissão:

```powershell
createdb -h 127.0.0.1 -p 5432 -U postgres nexo_gestao
psql -h 127.0.0.1 -p 5432 -U postgres -d nexo_gestao -c "GRANT CREATE ON DATABASE nexo_gestao TO nexo_app"
pg_restore -h 127.0.0.1 -p 5432 -U nexo_app --no-owner --no-acl -d nexo_gestao "$env:USERPROFILE\Documents\nexo-backup.dump"
psql -h 127.0.0.1 -p 5432 -U postgres -d nexo_gestao -c "REVOKE CREATE ON DATABASE nexo_gestao FROM nexo_app"
```

O `GRANT CREATE` é temporário e permite ao papel da aplicação recriar o schema do backup; revogue-o após a restauração. Se o destino já tiver objetos, pare a aplicação e restaure em um banco vazio separado antes de substituir dados: guarde a cópia anterior e só troque o banco depois de confirmar a restauração.

## Proteção dos dados

- PostgreSQL **não criptografa automaticamente** os arquivos do banco por padrão. “Criptografar o banco” pode significar criptografia da conexão, criptografia do disco/arquivos ou criptografia de campos; são proteções diferentes.
- O JDBC está configurado com `sslmode=prefer`: tentará TLS se o servidor local oferecer SSL, mas continuará sem TLS se ele não estiver configurado. No acesso por `localhost`, o tráfego permanece na mesma máquina e não sai para a rede. Não considere `prefer` uma verificação de identidade do servidor; TLS autenticado exigiria certificados e `sslmode=verify-full` devidamente configurados.
- Para proteger os arquivos do banco e backups quando o computador estiver desligado, habilite criptografia completa do disco do Windows (por exemplo, BitLocker) e mantenha a chave de recuperação protegida separadamente.
- Use senha forte e única para o papel local da aplicação; não a grave em código, documentação, exemplos, logs ou controle de versão. `.env` está ignorado pelo Git; mantenha credenciais somente no ambiente local.
- A aplicação não registra senhas nem tokens. Não habilite logs SQL ou de requisições que exponham dados pessoais sem revisar o conteúdo.
- Criptografia de campos não foi implementada. Se for necessária, use uma biblioteca estabelecida, como Google Tink (AEAD), e mantenha a chave em um cofre do sistema operacional/Windows Credential Manager, nunca no banco ou no repositório. Campos criptografados deixam de suportar buscas, ordenação e índices convencionais; índices de igualdade exigiriam desenho específico e podem revelar padrões. Avalie essa consequência antes de cifrar campos pesquisáveis.
