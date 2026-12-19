package com.shop.service;

import com.shop.dto.OrderResponse;
import com.shop.dto.PageResponse;
import com.shop.entity.Order;
import com.shop.entity.OrderItem;
import com.shop.entity.OrderStatus;
import com.shop.entity.Product;
import com.shop.entity.User;
import com.shop.exception.BadRequestException;
import com.shop.exception.ConflictException;
import com.shop.exception.ResourceNotFoundException;
import com.shop.repository.CartRepository;
import com.shop.repository.OrderRepository;
import com.shop.repository.ProductRepository;
import com.shop.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class OrderServiceImpl implements OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderServiceImpl.class);

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final CartRepository cartRepository;
    private final ProductCacheEvictor cacheEvictor;

    public OrderServiceImpl(OrderRepository orderRepository,
                            ProductRepository productRepository,
                            UserRepository userRepository,
                            CartRepository cartRepository,
                            ProductCacheEvictor cacheEvictor) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.cartRepository = cartRepository;
        this.cacheEvictor = cacheEvictor;
    }

    /**
     * One database transaction: lock the product rows (ascending id order), verify and decrement
     * stock, persist the order. If anything fails, everything rolls back and no stock is lost.
     * The Redis cart is cleared only after the transaction has committed.
     */
    @Override
    @Transactional
    public OrderResponse checkout(Long userId) {
        Map<Long, Integer> cart = cartRepository.getItems(userId);
        if (cart.isEmpty()) {
            throw new BadRequestException("Cart is empty");
        }

        List<Long> productIds = cart.keySet().stream().sorted().toList();
        List<Product> products = productRepository.findAllByIdForUpdate(productIds);
        if (products.size() != productIds.size()) {
            throw new ConflictException("Some items in your cart are no longer available");
        }

        User user = userRepository.getReferenceById(userId);
        Order order = new Order(user);
        for (Product product : products) {
            if (!product.isActive()) {
                throw new ConflictException("Product is no longer available: " + product.getName());
            }
            int quantity = cart.get(product.getId());
            product.decreaseStock(quantity); // throws InsufficientStockException -> full rollback
            order.addItem(product, quantity);
        }

        Order saved = orderRepository.save(order);
        OrderResponse response = OrderResponse.from(saved);

        afterCommit(() -> {
            cartRepository.clear(userId);
            cacheEvictor.evict(productIds);
        });
        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<OrderResponse> getMyOrders(Long userId, Pageable pageable) {
        Page<Order> page = orderRepository.findByUserId(userId, pageable);
        return PageResponse.from(page.map(OrderResponse::from));
    }

    @Override
    @Transactional(readOnly = true)
    public OrderResponse getMyOrder(Long userId, Long orderId) {
        // Another user's order is reported as "not found" so ids cannot be probed.
        return orderRepository.findByIdAndUserId(orderId, userId)
                .map(OrderResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
    }

    @Override
    @Transactional
    public OrderResponse cancel(Long userId, Long orderId) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .filter(o -> o.getUser().getId().equals(userId))
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));

        order.cancel(); // only PENDING_PAYMENT may be cancelled

        Map<Long, Integer> quantities = order.getItems().stream()
                .collect(Collectors.toMap(OrderItem::getProductId, OrderItem::getQuantity, Integer::sum));
        List<Long> productIds = quantities.keySet().stream().sorted().toList();
        for (Product product : productRepository.findAllByIdForUpdate(productIds)) {
            product.increaseStock(quantities.get(product.getId()));
        }

        afterCommit(() -> cacheEvictor.evict(productIds));
        return OrderResponse.from(order);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<OrderResponse> getAllOrders(OrderStatus status, Pageable pageable) {
        Page<Order> page = status == null
                ? orderRepository.findAll(pageable)
                : orderRepository.findByStatus(status, pageable);
        return PageResponse.from(page.map(OrderResponse::from));
    }

    @Override
    @Transactional(readOnly = true)
    public OrderResponse getOrder(Long orderId) {
        return orderRepository.findById(orderId)
                .map(OrderResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
    }

    @Override
    @Transactional
    public OrderResponse updateStatus(Long orderId, OrderStatus target) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        switch (target) {
            case SHIPPED -> order.ship();
            case DELIVERED -> order.deliver();
            default -> throw new BadRequestException("Status can only be changed to SHIPPED or DELIVERED");
        }
        return OrderResponse.from(order);
    }

    /** Runs the action once the surrounding transaction commits (immediately if there is none). */
    private static void afterCommit(Runnable action) {
        Runnable safe = () -> {
            try {
                action.run();
            } catch (RuntimeException ex) {
                // The order is already committed; a Redis hiccup must not turn that into an error.
                log.warn("Post-commit action failed: {}", ex.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    safe.run();
                }
            });
        } else {
            safe.run();
        }
    }
}
