package com.ankan.flashsale.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @Test
    void keepsTheClientsIdAndClearsItAfterwards() throws Exception {
        request.addHeader(CorrelationIdFilter.HEADER, "checkout-42");
        var duringRequest = new AtomicReference<String>();

        filter.doFilter(request, response, (req, res) -> duringRequest.set(MDC.get(CorrelationIdFilter.MDC_KEY)));

        assertThat(duringRequest).hasValue("checkout-42");
        assertThat(response.getHeader(CorrelationIdFilter.HEADER)).isEqualTo("checkout-42");
        assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isNull();
    }

    @Test
    void generatesAnIdWhenNoneIsSent() throws Exception {
        filter.doFilter(request, response, (req, res) -> { });

        assertThat(response.getHeader(CorrelationIdFilter.HEADER)).hasSize(36);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "a b", "x\nERROR forged log line",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"})
    void replacesUnsafeIds(String unsafe) throws Exception {
        request.addHeader(CorrelationIdFilter.HEADER, unsafe);

        filter.doFilter(request, response, (req, res) -> { });

        assertThat(response.getHeader(CorrelationIdFilter.HEADER)).isNotEqualTo(unsafe).hasSize(36);
    }
}
