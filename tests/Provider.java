import com.sun.net.httpserver.*;
import java.net.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.io.IOException;
import java.util.concurrent.Executors;

/** Local provider simulator. A persisted decision precedes the optional delayed reply. */
public class Provider {
    private static final Path DATA=Path.of("/data");
    private record Reply(int status,String body,boolean delay) {}

    public static void main(String[] args) throws Exception {
        byte[] auth=("Bearer "+Files.readString(Path.of("/keys/token"))).getBytes(StandardCharsets.UTF_8);
        var server=HttpServer.create(new InetSocketAddress(8090),32);
        server.createContext("/v1/", exchange -> {
            try (exchange) {
                String supplied=exchange.getRequestHeaders().getFirst("Authorization");
                if (supplied==null || !MessageDigest.isEqual(auth,supplied.getBytes(StandardCharsets.UTF_8))) {
                    exchange.sendResponseHeaders(401,-1);
                    return;
                }
                Reply result=process(exchange);
                if (result.delay) {
                    try { Thread.sleep(5000); }
                    catch (InterruptedException stopped) { Thread.currentThread().interrupt(); }
                }
                byte[] body=result.body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type","application/json");
                exchange.sendResponseHeaders(result.status,body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
    }

    private static synchronized Reply process(HttpExchange exchange) throws IOException {
        String[] parts=exchange.getRequestURI().getPath().split("/");
        if (parts.length!=4 || !parts[2].matches("[0-9]+") || !parts[3].matches("[0-9a-f-]{36}")
                || !parts[3].equals(exchange.getRequestHeaders().getFirst("Idempotency-Key")))
            return new Reply(400,"{}",false);
        Path file=DATA.resolve(parts[2]+"-"+parts[3]);
        String mode=Files.exists(DATA.resolve("mode")) ? Files.readString(DATA.resolve("mode")).trim() : "success";
        if (mode.equals("down")) return new Reply(503,"{}",false);
        boolean post=exchange.getRequestMethod().equals("POST");
        String operation=post ? new String(exchange.getRequestBody().readNBytes(4096),StandardCharsets.UTF_8) : "";
        if (Files.exists(file)) {
            String saved=Files.readString(file);
            if (post && !saved.endsWith("\"operation\":"+operation+"}")) return new Reply(409,"{}",false);
            return new Reply(200,saved,false);
        }
        if (!post) return new Reply(200,"{\"state\":\"ABSENT\"}",false);
        String state=mode.equals("decline") ? "DECLINED" : "SUCCEEDED";
        String result="{\"state\":\""+state+"\",\"operation\":"+operation+"}";
        Path temp=Files.createTempFile(DATA,"operation",".tmp");
        Files.writeString(temp,result);
        Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE);
        return new Reply(200,result,mode.equals("timeout"));
    }
}
