package dev.achievement.app;

import com.sun.net.httpserver.HttpServer;
import dev.achievement.app.data.*;
import dev.achievement.app.service.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AchievementAiTest {
    @Test void sendsCategoryAsDataAndCreatesOnlySelectedIncompleteAchievements(@TempDir Path dir) throws Exception {
        var request = new AtomicReference<String>();
        var auth = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/v1/chat/completions", exchange -> {
            try (exchange) {
                request.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
                auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
                byte[] bytes = """
                        {"choices":[{"message":{"content":"[{\\"title\\":\\"初次远足\\",\\"description\\":\\"完成一次独立规划的远足\\",\\"rarity\\":\\"COMMON\\"},{\\"title\\":\\"长途纪念\\",\\"description\\":\\"完成一次多日徒步\\",\\"rarity\\":\\"RARE\\"}]"}}]}
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try (var db = Database.open(dir.resolve("ai.db"))) {
            var uri = AchievementAi.endpoint("http://127.0.0.1:"+server.getAddress().getPort()+"/v1/chat/completions");
            var suggestions = AchievementAi.generate(uri,"local-model","test-key","徒步","记录远足经历",5);
            assertEquals(2,suggestions.size());
            assertEquals("Bearer test-key",auth.get());
            assertTrue(request.get().contains("记录远足经历"));
            assertTrue(request.get().contains("个人成就系统"));
            assertTrue(request.get().contains("\"role\":\"user\",\"content\":\""));
            var repo = new AchievementRepository(db);
            var categoryService = new CategoryService(db,new CategoryRepository(db),repo,Clock.systemUTC());
            var category = categoryService.createCategory("徒步","记录远足经历",suggestions.subList(1,2));
            var achievement = repo.findAll().stream().filter(a -> a.categoryId()==category.id()).findFirst().orElseThrow();
            assertEquals("长途纪念",achievement.title());
            assertFalse(achievement.completed());
            assertFalse(achievement.automatic());
            assertEquals(1,repo.findAll().stream().filter(a -> a.categoryId()==category.id()).count());
        } finally { server.stop(0); }
    }

    @Test void acceptsHttpsOrLoopbackOnly() {
        assertThrows(IllegalArgumentException.class, () -> AchievementAi.endpoint("http://example.com/v1/chat/completions"));
        assertThrows(IllegalArgumentException.class, () -> AchievementAi.endpoint("https://example.com/v1"));
        assertEquals("https",AchievementAi.endpoint("https://example.com/v1/chat/completions").getScheme());
    }
}
