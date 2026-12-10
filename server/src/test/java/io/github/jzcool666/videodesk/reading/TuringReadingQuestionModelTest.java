// 用本机 HTTP 服务查看实际发送的选区或图片，检查画面提问不会顺带发送整段转写或私有对象地址。
package io.github.jzcool666.videodesk.reading;

import static io.github.jzcool666.videodesk.reading.ReadingQuestionModels.*;
import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;

class TuringReadingQuestionModelTest {
    ObjectMapper json=new ObjectMapper();
    Snapshot selection=new Snapshot("v","segment-0",0,60000,"ASR","selected original","What does this mean?");
    @Test void sendsOnlySelectionAndUsesOneBoundedTuringRequest() throws Exception {
        var received=new AtomicReference<String>();var calls=new AtomicInteger();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/chat/completions",exchange->{
            received.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));calls.incrementAndGet();
            byte[] response="{\"model\":\"deepseek-flash\",\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"answer\\\":\\\"Explanation\\\",\\\"insufficient\\\":false,\\\"citations\\\":[{\\\"quote\\\":\\\"selected original\\\"}]}\"}}],\"usage\":{\"prompt_tokens\":12,\"completion_tokens\":8}}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,response.length);exchange.getResponseBody().write(response);exchange.close();
        });server.start();
        try {
            var model=new TuringReadingQuestionModel("fixture-key","http://127.0.0.1:"+server.getAddress().getPort(),"deepseek-flash",json,null);
            assertEquals("Explanation",model.answer(selection).answer().answer());
            var body=json.readTree(received.get());assertEquals(2500,body.get("max_tokens").intValue());
            assertEquals("disabled",body.path("thinking").path("type").asText());
            assertEquals(selection,json.readValue(body.path("messages").path(1).path("content").asText(),SelectionWrapper.class).selection());
            assertEquals(1,calls.get());assertFalse(body.has("tools"));
        } finally {server.stop(0);}
    }
    record SelectionWrapper(Snapshot selection) {}
    @Test void visualRequestSendsActualImageWithoutAnyTranscriptOrPrivateStorageUrl()throws Exception {
        var received=new AtomicReference<String>();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/chat/completions",exchange->{
            received.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            byte[] bytes="{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"answer\\\":\\\"A visible chart\\\",\\\"insufficient\\\":false,\\\"citations\\\":[]}\"}}]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,bytes.length);exchange.getResponseBody().write(bytes);exchange.close();
        });server.start();
        try {
            var images=mock(ReadingFrameImages.class);var identity=new FrameIdentity(0,"http://private-storage/bucket/evidence-frames/secret.png",12345L,"d".repeat(64));
            when(images.dataUrl(identity)).thenReturn("data:image/png;base64,cGl4ZWxz");
            var model=new TuringReadingQuestionModel("fixture-key","http://127.0.0.1:"+server.getAddress().getPort(),"deepseek-flash",json,images);
            model.answer(new Snapshot("v","segment-0",0,60000,"FRAME","DO NOT SEND TRANSCRIPT","What is visible?",identity));
            var content=json.readTree(received.get()).path("messages").path(1).path("content");
            assertEquals("image_url",content.path(1).path("type").asText());
            assertEquals("data:image/png;base64,cGl4ZWxz",content.path(1).path("image_url").path("url").asText());
            assertFalse(received.get().contains("DO NOT SEND TRANSCRIPT"));assertFalse(received.get().contains("private-storage"));
            verify(images,times(1)).dataUrl(identity);
        }finally{server.stop(0);}
    }
    @Test void providerErrorsAreSanitizedAndNeverAutomaticallyRetried() throws Exception {
        var calls=new AtomicInteger();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/chat/completions",exchange->{calls.incrementAndGet();byte[] data="private provider body".getBytes();
            exchange.sendResponseHeaders(503,data.length);exchange.getResponseBody().write(data);exchange.close();});server.start();
        try {
            var model=new TuringReadingQuestionModel("fixture-key","http://127.0.0.1:"+server.getAddress().getPort(),"deepseek-flash",json,null);
            var error=assertThrows(ReadingQuestionModel.Failure.class,()->model.answer(selection));
            assertFalse(error.getMessage().contains("private"));assertEquals(1,calls.get());
        } finally {server.stop(0);}
    }
}
