package com.ankan.flashsale.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.ankan.flashsale.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class ProductApiTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private ProductRepository products;

    @Test
    void createsAProduct() {
        long before = products.count();

        var result = create("""
                {"name": "Air Zero", "imageUrl": "https://example.com/a.png", "pricePaise": 1299900}""");

        assertThat(result).hasStatus(201);
        assertThat(result).bodyJson().extractingPath("$.pricePaise").isEqualTo(1299900);
        assertThat(result).bodyJson().extractingPath("$.id").isNotNull();
        assertThat(products.count()).isEqualTo(before + 1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {"name": " ", "pricePaise": 100}                                        | name
            {"name": "Shoe"}                                                        | pricePaise
            {"name": "Shoe", "pricePaise": 0}                                       | pricePaise
            {"name": "Shoe", "pricePaise": 100, "imageUrl": "javascript:alert(1)"}  | imageUrl
            """)
    void rejectsInvalidFields(String json, String field) {
        var result = create(json);

        assertThat(result).hasStatus(400);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("VALIDATION_FAILED");
        assertThat(result).bodyJson().extractingPath("$.errors[0].field").isEqualTo(field);
    }

    @Test
    void rejectsFractionalPaiseInsteadOfTruncating() {
        assertThat(create("{\"name\": \"Shoe\", \"pricePaise\": 100.5}")).hasStatus(400);
    }

    private MvcTestResult create(String json) {
        return mvc.post().uri("/api/admin/products").header("Authorization", adminToken())
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }
}
