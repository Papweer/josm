// License: GPL. For details, see LICENSE file.
package org.openstreetmap.josm.tools;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openstreetmap.josm.io.NetworkManager;
import org.openstreetmap.josm.testutils.annotations.BasicPreferences;
import org.openstreetmap.josm.testutils.annotations.BasicWiremock;
import org.openstreetmap.josm.testutils.annotations.HTTP;

import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;

/**
 * A request that is canceled with {@link HttpClient#disconnect()} is not reported as a network problem.
 */
@BasicPreferences
@BasicWiremock
@HTTP
class HttpClientCancelTest {
    private final List<LogRecord> warnings = Collections.synchronizedList(new ArrayList<>());
    private final Handler handler = new Handler() {
        @Override
        public void publish(LogRecord logRecord) {
            if (logRecord.getLevel().intValue() >= Level.WARNING.intValue()) {
                warnings.add(logRecord);
            }
        }

        @Override
        public void flush() {
            // nothing to flush
        }

        @Override
        public void close() {
            // nothing to close
        }
    };

    @BeforeEach
    void setUp() {
        NetworkManager.clearNetworkErrors();
        Logging.getLogger().addHandler(handler);
    }

    @AfterEach
    void tearDown() {
        Logging.getLogger().removeHandler(handler);
        NetworkManager.clearNetworkErrors();
    }

    /**
     * Canceling a request that waits for the server ends it with an exception, but without a warning or a network error.
     * @param wireMock the server that takes too long to answer
     * @throws Exception if the request can't be started
     */
    @Test
    void testCanceledRequest(WireMockRuntimeInfo wireMock) throws Exception {
        wireMock.getWireMock().register(get(urlEqualTo("/slow")).willReturn(aResponse().withStatus(200).withFixedDelay(10_000)));
        final HttpClient client = HttpClient.create(URI.create(wireMock.getHttpBaseUrl() + "/slow").toURL());
        final CompletableFuture<HttpClient.Response> request = CompletableFuture.supplyAsync(() -> {
            try {
                return client.connect();
            } catch (IOException e) {
                throw new JosmRuntimeException(e);
            }
        });
        // long enough for the client to wait for the answer
        Thread.sleep(500);
        assertFalse(request.isDone());

        client.disconnect();

        final ExecutionException e = assertThrows(ExecutionException.class, () -> request.get(5, TimeUnit.SECONDS));
        assertInstanceOf(IOException.class, Utils.getRootCause(e));
        assertEquals(Collections.emptyList(), warnings);
        assertEquals(Collections.emptyMap(), NetworkManager.getNetworkErrors());
    }

    /**
     * A connection that breaks is still logged and recorded.
     * @param wireMock the server that closes the connection
     * @throws Exception if the URL is not valid
     */
    @Test
    void testBrokenConnection(WireMockRuntimeInfo wireMock) throws Exception {
        wireMock.getWireMock().register(get(urlEqualTo("/broken")).willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));
        final URL url = URI.create(wireMock.getHttpBaseUrl() + "/broken").toURL();
        final HttpClient client = HttpClient.create(url);

        assertThrows(IOException.class, client::connect);

        assertFalse(warnings.isEmpty());
        assertTrue(NetworkManager.getNetworkErrors().containsKey(url.toExternalForm()));
    }
}
