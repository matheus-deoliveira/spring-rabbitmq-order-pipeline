package io.github.matheus_oliveira.spring_rabbitmq_order_pipeline.service;

import io.github.matheus_oliveira.spring_rabbitmq_order_pipeline.config.RabbitMQConfig;
import io.github.matheus_oliveira.spring_rabbitmq_order_pipeline.model.Order;
import io.github.matheus_oliveira.spring_rabbitmq_order_pipeline.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class OrderService {
    private final OrderRepository _orderRepository;
    private final RabbitTemplate rabbitTemplate;

    public Order createOrder(Order order) {
        // Set the initial status and save
        order.setStatus("PENDING");
        Order savedOrder = _orderRepository.save(order);

        // Publish to the RabbitMQ exchange
        rabbitTemplate.convertAndSend(
                RabbitMQConfig.EXCHANGE_NAME,
                RabbitMQConfig.ROUTING_KEY,
                savedOrder
        );

        return savedOrder;
    }
}
