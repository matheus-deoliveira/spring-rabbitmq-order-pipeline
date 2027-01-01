# 📦 Spring RabbitMQ Order Pipeline

![Java](https://img.shields.io/badge/Java-21-orange.svg)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.0.6-brightgreen.svg)
![RabbitMQ](https://img.shields.io/badge/RabbitMQ-3-FF6600.svg)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-15-336791.svg)
![Docker](https://img.shields.io/badge/Docker-Ready-blue.svg)

**In short (English):** an order API that saves the order, answers right away and does the slow work in the background through RabbitMQ. Failed messages are tried up to three times and then moved to a dead-letter queue. Java 21, Spring Boot 4 and PostgreSQL. It is a study project; see [Limites conhecidos](#limites-conhecidos) for what is still missing.

API de gerenciamento de pedidos baseada em uma arquitetura orientada a eventos (Event-Driven Architecture). O projeto implementa o fluxo completo de criação e processamento assíncrono de pedidos utilizando Spring Boot e RabbitMQ. É um projeto de estudo, com foco em resiliência: novas tentativas, fila de falhas e consumo idempotente.

## 💡 O Problema e a Solução

Em APIs REST tradicionais, requisições que exigem integrações complexas (como gateways de pagamento ou emissão de notas fiscais) mantêm a conexão aberta, consumindo recursos e degradando a experiência do usuário. 

Este projeto resolve esse gargalo através do **desacoplamento assíncrono**:
1. A API recebe a requisição, persiste o estado inicial no banco (`PENDING`) e publica o evento em uma fila.
2. O usuário recebe a resposta em milissegundos.
3. O *Consumer* (Worker) escuta a fila e processa os pedidos no seu próprio ritmo. Em um pico, o trabalho demorado espera na fila.

## 🏗️ Arquitetura

O projeto segue uma arquitetura orientada a eventos (EDA). O fluxo de vida de um pedido está representado abaixo:

```mermaid
sequenceDiagram
    participant C as Cliente
    participant A as API REST
    participant DB as PostgreSQL
    participant R as RabbitMQ
    participant W as Worker (Consumer)

    C->>A: POST /orders (Produto, Valor)
    A->>DB: Salva pedido com status PENDING
    A->>R: Publica evento "OrderCreatedEvent"
    A-->>C: Retorna 200 OK (Rápido)
    
    R-->>W: Entrega evento de modo assíncrono
    W->>W: Processa regras de negócio pesadas
    W->>DB: Atualiza pedido para PROCESSED
```

## Por que RabbitMQ

O projeto precisa de uma fila de trabalho: cada pedido é processado por um consumidor e depois sai da fila. Para este caso, o RabbitMQ já traz pronto:

* **Confirmação de entrega:** a mensagem só sai da fila quando o processamento termina. Se o consumidor cair no meio, ela é entregue de novo.
* **Fila de falhas:** a mensagem que não pôde ser processada vai para outra fila, sem travar as demais.
* **Divisão da carga:** vários consumidores leem a mesma fila.

Outras opções:

* **Tabela de tarefas no PostgreSQL** (`SKIP LOCKED`): atende bem um volume modesto, sem um serviço a mais, e grava pedido e tarefa na mesma transação.
* **Kafka:** faz mais sentido quando é preciso guardar o histórico de eventos e relê-lo depois.

## Limites conhecidos

* **Salvar e publicar são dois passos.** Se o RabbitMQ cair entre eles, o pedido fica em `PENDING` sem mensagem na fila. O caminho é gravar o evento na mesma transação (*outbox*).
* **A conferência de idempotência não trava o registro.** Ela ignora a repetição de um pedido já concluído, mas duas cópias processadas ao mesmo tempo ainda podem passar.
* **Não há consulta do resultado.** A API cria o pedido, mas não tem um `GET` para acompanhar o status.
* **Pedido com falha continua em `PENDING`.** A mensagem vai para a fila de falhas, e o status no banco não muda.

## 🚀 Como executar localmente

### 1. Subir a Infraestrutura (PostgreSQL e RabbitMQ)
Certifique-se de ter o Docker instalado e rodando. Na raiz do projeto, execute:
```bash
docker-compose up -d

```

*(O painel do RabbitMQ estará disponível em `http://localhost:15672` com as credenciais `admin` / `password`).*

### 2. Iniciar a Aplicação Spring Boot

Utilize o Maven Wrapper para compilar e iniciar o serviço na porta 8080:

```bash
./mvnw clean spring-boot:run

```

## 🧪 Como testar

### Requisição Simples

Envie um pedido para a API e observe os logs da aplicação processando a fila:

```bash
curl -X POST http://localhost:8080/orders \
     -H "Content-Type: application/json" \
     -d '{"product": "Teclado Keychron K3 Max", "amount": 750.00}'

```

### Stress Test (Simulação de Carga)

Para visualizar o comportamento da fila absorvendo um pico de requisições, execute o loop abaixo em seu terminal e observe o painel do RabbitMQ:

```bash
for i in {1..20}; do
  curl -s -X POST http://localhost:8080/orders \
  -H "Content-Type: application/json" \
  -d "{\"product\": \"Produto de Teste $i\", \"amount\": $((i * 50)).00}" &
done

```

## 🗺️ Roadmap e Próximos Passos (Em Desenvolvimento)

Esta seção documenta a evolução da arquitetura do projeto rumo a um padrão de excelência corporativa.

* [x] **Configurar uma DLQ (Dead Letter Queue):** Em sistemas de pagamento, se uma mensagem falhar, ela não pode ser perdida nem travar a fila principal. Configurar o RabbitMQ para rotear mensagens falhas (ex: erro temporário no banco) para uma fila de "mensagens mortas" para análise e reprocessamento posterior.
* [x] **Aumentar a Concorrência (Workers):** Otimizar a vazão da fila adicionando a propriedade `spring.rabbitmq.listener.simple.concurrency=5` no `application.properties`, permitindo o processamento paralelo de múltiplos pedidos simultaneamente.
* [x] **Idempotência no Consumo:** Adicionar uma trava de segurança no `OrderConsumer` para verificar se o pedido já consta com status `PROCESSED` no banco de dados antes de executar a regra de negócio. Isso evita reprocessar um pedido já concluído quando a mensagem é entregue de novo.
* [x] **CI/CD e Segurança (DevSecOps):** Workflow no GitHub Actions que compila o projeto, gera a imagem Docker e usa o Trivy para procurar vulnerabilidades nela. Os testes ainda não rodam na esteira, porque dependem do banco.