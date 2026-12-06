package kr.clubmate;

import kr.clubmate.ai.*;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import java.net.*;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;

/** Transport is exercised against a local fake provider; no real API key or external request. */
class GeminiGatewayTests {
    HttpServer server;
    AtomicReference<String> path=new AtomicReference<>(),key=new AtomicReference<>(),body=new AtomicReference<>();
    AtomicInteger calls=new AtomicInteger();
    String reply;int status;
    @BeforeEach void start() throws Exception {
        status=200;reply="{\"candidates\":[{\"finishReason\":\"STOP\",\"content\":{\"parts\":[{\"text\":\"hidden reasoning\",\"thought\":true},{\"text\":\"{\\\"summary\\\":\\\"정상 응답\\\"}\"}]}}]}";
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{
            calls.incrementAndGet();path.set(exchange.getRequestURI().getPath());key.set(exchange.getRequestHeaders().getFirst("x-goog-api-key"));body.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            byte[] bytes=reply.getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(status,bytes.length);exchange.getResponseBody().write(bytes);exchange.close();
        });server.start();
    }
    @AfterEach void stop(){server.stop(0);}
    GeminiGateway gateway(String credential){return new GeminiGateway(credential,"gemini-unit-test",URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/v1beta/models/"),HttpClient.newHttpClient());}
    @Test void sendsStructuredServerOnlyRequestAndReadsOnlyNonThoughtJson() {
        var result=gateway("synthetic-test-key").generate("검토만 수행",Map.of("text","합성 입력"),Map.of("type","object"));
        assertEquals("정상 응답",result.get("summary"));
        assertEquals("/v1beta/models/gemini-unit-test:generateContent",path.get());assertEquals("synthetic-test-key",key.get());
        var request=GeminiGateway.object(GeminiGateway.JSON.readValue(body.get(),Map.class));
        assertEquals("application/json",GeminiGateway.object(request.get("generationConfig")).get("responseMimeType"));
        assertTrue(GeminiGateway.object(request.get("generationConfig")).containsKey("responseJsonSchema"));
        assertFalse(body.get().contains("synthetic-test-key"));assertFalse(request.containsKey("tools"));
    }
    @Test void missingKeyMakesNoProviderCall() {
        var gateway=gateway("");assertFalse(gateway.configured());
        assertThrows(GeminiGateway.Unavailable.class,()->gateway.generate("",Map.of(),Map.of()));assertEquals(0,calls.get());
    }
    @Test void refusesErrorBlockedTruncatedAndMalformedProviderResponsesWithoutLeakingBodies() {
        var gateway=gateway("synthetic-test-key");
        for(String invalid:List.of("{\"error\":\"private-provider-diagnostic\"}","{\"candidates\":[]}","{\"candidates\":[{\"finishReason\":\"MAX_TOKENS\",\"content\":{\"parts\":[{\"text\":\"{}\"}]}}]}","not json")){
            reply=invalid;var error=assertThrows(GeminiGateway.Unavailable.class,()->gateway.generate("",Map.of(),Map.of()));assertNull(error.getMessage());
        }
        status=401;reply="private-provider-diagnostic";assertThrows(GeminiGateway.Unavailable.class,()->gateway.generate("",Map.of(),Map.of()));
    }
}
