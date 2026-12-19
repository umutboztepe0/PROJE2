package com.shop.service;

import com.shop.dto.CartItemRequest;
import com.shop.dto.CartItemResponse;
import com.shop.dto.CartResponse;
import com.shop.entity.Product;
import com.shop.exception.BadRequestException;
import com.shop.exception.InsufficientStockException;
import com.shop.exception.ResourceNotFoundException;
import com.shop.repository.CartRepository;
import com.shop.repository.ProductRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The cart lives in Redis (fast, expiring). Stock checks here are advisory so the user gets early
 * feedback; the authoritative, locked stock check happens at checkout (OrderService).
 */
@Service
public class CartServiceImpl implements CartService {

    static final int MAX_DISTINCT_ITEMS = 50;

    private final CartRepository cartRepository;
    private final ProductRepository productRepository;

    public CartServiceImpl(CartRepository cartRepository, ProductRepository productRepository) {
        this.cartRepository = cartRepository;
        this.productRepository = productRepository;
    }

    @Override
    public CartResponse getCart(Long userId) {
        return buildResponse(userId, cartRepository.getItems(userId));
    }

    @Override
    public CartResponse addItem(Long userId, CartItemRequest request) {
        Product product = activeProduct(request.productId());
        Map<Long, Integer> items = cartRepository.getItems(userId);

        int current = items.getOrDefault(product.getId(), 0);
        if (current == 0 && items.size() >= MAX_DISTINCT_ITEMS) {
            throw new BadRequestException("Cart cannot contain more than " + MAX_DISTINCT_ITEMS + " different products");
        }
        int newQuantity = current + request.quantity();
        ensureStock(product, newQuantity);

        cartRepository.setQuantity(userId, product.getId(), newQuantity);
        return getCart(userId);
    }

    @Override
    public CartResponse updateQuantity(Long userId, Long productId, int quantity) {
        Map<Long, Integer> items = cartRepository.getItems(userId);
        if (!items.containsKey(productId)) {
            throw new ResourceNotFoundException("Item is not in the cart");
        }
        Product product = activeProduct(productId);
        ensureStock(product, quantity);

        cartRepository.setQuantity(userId, productId, quantity);
        return getCart(userId);
    }

    @Override
    public CartResponse removeItem(Long userId, Long productId) {
        cartRepository.remove(userId, productId);
        return getCart(userId);
    }

    @Override
    public void clear(Long userId) {
        cartRepository.clear(userId);
    }

    private Product activeProduct(Long productId) {
        return productRepository.findByIdAndActiveTrue(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
    }

    private static void ensureStock(Product product, int quantity) {
        if (quantity > product.getStockQuantity()) {
            throw new InsufficientStockException(product.getName());
        }
    }

    private CartResponse buildResponse(Long userId, Map<Long, Integer> items) {
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        if (items.isEmpty()) {
            return new CartResponse(List.of(), 0, total);
        }

        Map<Long, Product> products = productRepository.findAllById(items.keySet()).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));

        List<CartItemResponse> lines = new ArrayList<>();
        int totalItems = 0;
        for (Map.Entry<Long, Integer> entry : new TreeMap<>(items).entrySet()) {
            Product product = products.get(entry.getKey());
            if (product == null || !product.isActive()) {
                // The product was removed from the catalog after it was added: drop it silently.
                cartRepository.remove(userId, entry.getKey());
                continue;
            }
            int quantity = entry.getValue();
            BigDecimal lineTotal = product.getPrice().multiply(BigDecimal.valueOf(quantity));
            lines.add(new CartItemResponse(product.getId(), product.getName(), product.getPrice(), quantity, lineTotal));
            total = total.add(lineTotal);
            totalItems += quantity;
        }
        return new CartResponse(lines, totalItems, total);
    }
}
