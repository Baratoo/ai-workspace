package dev.aiworkspace.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.aiworkspace.BackendTest;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class LocalApiSecurityFilterTest extends BackendTest {

    private static final String STATUS = "/api/system/status";

    @Test
    void acceptsTheDesktopToken() throws Exception {
        assertThat(send(request(STATUS)).statusCode()).isEqualTo(200);
    }

    @Test
    void rejectsMissingAndWrongTokenEvenOnUnknownRoutes() throws Exception {
        var uri = "http://127.0.0.1:" + port;
        assertThat(send(HttpRequest.newBuilder(URI.create(uri + STATUS))).statusCode())
                .isEqualTo(401);
        assertThat(send(HttpRequest.newBuilder(URI.create(uri + "/qualquer"))).statusCode())
                .isEqualTo(401);
        assertThat(send(request(STATUS).setHeader("Authorization", "Bearer errado")).statusCode())
                .isEqualTo(401);
    }

    @Test
    void rejectsBrowserOriginEvenWithValidToken() throws Exception {
        assertThat(send(request(STATUS).header("Origin", "https://exemplo.com")).statusCode())
                .isEqualTo(403);
        assertThat(send(request(STATUS).header("Origin", "null")).statusCode()).isEqualTo(403);
    }

    @Test
    void rejectsForeignHostToPreventDnsRebinding() throws Exception {
        try (var socket = new Socket(InetAddress.getByName("127.0.0.1"), port)) {
            socket.getOutputStream()
                    .write(
                            ("GET "
                                            + STATUS
                                            + " HTTP/1.1\r\nHost: atacante.com:"
                                            + port
                                            + "\r\nAuthorization: Bearer "
                                            + TOKEN
                                            + "\r\nConnection: close\r\n\r\n")
                                    .getBytes(StandardCharsets.US_ASCII));
            var response =
                    new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(response).startsWith("HTTP/1.1 403");
        }
    }

    @Test
    void refusesWeakTokensAndNeverPrintsTheSecret() {
        assertThatThrownBy(() -> new ApiToken(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ApiToken("curto"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new ApiToken(TOKEN).toString()).doesNotContain(TOKEN);
    }
}
