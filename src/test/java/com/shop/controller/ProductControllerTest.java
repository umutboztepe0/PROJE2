package com.shop.controller;

import com.shop.config.SecurityConfig;
import com.shop.dto.PageResponse;
import com.shop.dto.ProductResponse;
import com.shop.entity.Role;
import com.shop.exception.GlobalExceptionHandler;
import com.shop.exception.ResourceNotFoundException;
import com.shop.security.CustomUserDetailsService;
import com.shop.security.JwtService;
import com.shop.security.RestSecurityExceptionHandler;
import com.shop.service.ProductService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static com.shop.TestData.principal;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.assertj.core.api.Assertions.assertThat;

@WebMvcTest(ProductController.class)
@Import({SecurityConfig.class, RestSecurityExceptionHandler.class, GlobalExceptionHandler.class})
class ProductControllerTest {

    private static final String VALID_BODY = """
            {"name":"Keyboard","description":"75% layout","price":89.90,"stockQuantity":25}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductService productService;
    @MockitoBean
    private JwtService jwtService;
    @MockitoBean
    private CustomUserDetailsService userDetailsService;

    private static ProductResponse sample() {
        return new ProductResponse(1L, "Keyboard", "75% layout", new BigDecimal("89.90"), 25, true, Instant.now());
    }

    @Test
    @DisplayName("GET /products is public and applies the default sort")
    void listIsPublic() throws Exception {
        when(productService.search(eq("key"), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(sample()), 0, 20, 1, 1));

        mockMvc.perform(get("/api/v1/products").param("q", "key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("Keyboard"))
                .andExpect(jsonPath("$.totalElements").value(1));

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(productService).search(eq("key"), captor.capture());
        assertThat(captor.getValue().getSort().getOrderFor("id")).isNotNull();
    }

    @Test
    @DisplayName("GET /products rejects sorting by a field that is not whitelisted")
    void invalidSort() throws Exception {
        mockMvc.perform(get("/api/v1/products").param("sort", "stockQuantity,asc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Unsupported sort property: stockQuantity"));

        verifyNoInteractions(productService);
    }

    @Test
    @DisplayName("GET /products/{id} is public")
    void getOne() throws Exception {
        when(productService.getById(1L)).thenReturn(sample());

        mockMvc.perform(get("/api/v1/products/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.price").value(89.9))
                .andExpect(jsonPath("$.stockQuantity").value(25));
    }

    @Test
    @DisplayName("GET /products/{id} returns 404 for unknown products")
    void getOneNotFound() throws Exception {
        when(productService.getById(9L)).thenThrow(new ResourceNotFoundException("Product not found"));

        mockMvc.perform(get("/api/v1/products/9"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Product not found"));
    }

    @Test
    @DisplayName("POST /products without a token is 401")
    void createAnonymous() throws Exception {
        mockMvc.perform(post("/api/v1/products").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(productService);
    }

    @Test
    @DisplayName("POST/PUT/DELETE /products as a plain USER is 403")
    void writesForbiddenForUser() throws Exception {
        mockMvc.perform(post("/api/v1/products").with(user(principal(7L, Role.USER)))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/products/1").with(user(principal(7L, Role.USER)))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/products/1").with(user(principal(7L, Role.USER))))
                .andExpect(status().isForbidden());

        verifyNoInteractions(productService);
    }

    @Test
    @DisplayName("POST /products as ADMIN creates a product (201)")
    void createAsAdmin() throws Exception {
        when(productService.create(any())).thenReturn(sample());

        mockMvc.perform(post("/api/v1/products").with(user(principal(1L, Role.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    @DisplayName("POST /products validates name, price and stock")
    void createValidation() throws Exception {
        mockMvc.perform(post("/api/v1/products").with(user(principal(1L, Role.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"price\":0,\"stockQuantity\":-1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations.length()").value(3));

        verifyNoInteractions(productService);
    }

    @Test
    @DisplayName("POST /products rejects a price with more than two decimals")
    void createPriceDigits() throws Exception {
        mockMvc.perform(post("/api/v1/products").with(user(principal(1L, Role.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"X\",\"price\":1.999,\"stockQuantity\":1}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("PUT and DELETE as ADMIN succeed")
    void updateAndDeleteAsAdmin() throws Exception {
        when(productService.update(eq(1L), any())).thenReturn(sample());

        mockMvc.perform(put("/api/v1/products/1").with(user(principal(1L, Role.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/products/1").with(user(principal(1L, Role.ADMIN))))
                .andExpect(status().isNoContent());

        verify(productService).delete(1L);
    }
}
