package com.bookworm;

import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OpenApiContractTest {
    @Test
    void theContractParsesWithoutErrorsAndCoversTheJourney() {
        SwaggerParseResult result = new OpenAPIV3Parser().readLocation("openapi/openapi.yaml", null, null);
        assertThat(result.getMessages()).isEmpty();
        assertThat(result.getOpenAPI()).isNotNull();
        assertThat(result.getOpenAPI().getOpenapi()).isEqualTo("3.1.0");
        var paths = result.getOpenAPI().getPaths();
        assertThat(paths).containsKeys(
                "/api/catalog/home",
                "/api/catalog/books",
                "/api/catalog/books/{slug}",
                "/api/cart",
                "/api/cart/quote",
                "/api/orders",
                "/api/orders/{orderId}/payments",
                "/api/wishlist/{bookId}");
        var payment = result.getOpenAPI().getPaths().get("/api/orders/{orderId}/payments").getPost();
        assertThat(payment.getParameters())
                .anySatisfy(p -> assertThat(p.getName()).isEqualTo("Idempotency-Key"));
    }
}
