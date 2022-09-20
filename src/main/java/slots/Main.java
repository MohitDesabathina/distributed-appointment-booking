package slots;

import java.time.*;
import software.amazon.dynamodb.services.local.embedded.DynamoDBEmbedded;
import software.amazon.dynamodb.services.local.shared.access.AmazonDynamoDBLocal;
import java.nio.file.*;
import java.util.*;

import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.*;


@SpringBootApplication

public class Main {
    public static void main(String[] args) throws Exception { var context=SpringApplication.run(Main.class,args);
        if(Boolean.getBoolean("slots.probe")){
            try(context){
                var web=(org.springframework.boot.web.server.context.WebServerApplicationContext)context;
                Path signal=Path.of(".runtime","probe-"+testId()+"-"+ProcessHandle.current().pid());
                Files.writeString(signal,Integer.toString(web.getWebServer().getPort()),StandardOpenOption.CREATE_NEW);
                for(int i=0;i<1200 && !Files.exists(Path.of(signal+".stop"));i++) Thread.sleep(100);
            }
        } }

    static String testId(){
        var id=System.getProperty("slots.testId","");
        if(!id.matches("[0-9a-f]{32}")) throw new IllegalArgumentException();
        return id;
    }

    @Bean(destroyMethod="shutdown")
    AmazonDynamoDBLocal engine() throws Exception {
        return open(Boolean.getBoolean("slots.probe")?"probeData-"+testId():"data");
    }
    static AmazonDynamoDBLocal open(String dir)throws Exception{
        var os=System.getProperty("os.name");
        var lib=os.startsWith("Windows")?"sqlite4java-win32-x64":os.startsWith("Mac")?"libsqlite4java-osx":"libsqlite4java-linux-amd64";
        var path=Path.of(".runtime/repo/com/almworks/sqlite4java",lib,"1.0.392").toAbsolutePath();
        System.setProperty("sqlite4java.library.path",path.toString());
        var file=Files.createDirectories(Path.of(".runtime",dir)).resolve("slots.db");
        return DynamoDBEmbedded.create(file.toFile(),true);
    }
    @Bean Store store(AmazonDynamoDBLocal engine){return new Store(engine.dynamoDbClient(),Clock.systemUTC());}
}

record View(String slot, long version, String owner, long until, List<String> queue, String status) {
    static View of(String key, State state, boolean past) {
        String status = past ? "Past" : state.owner() == null ? "Available" :
                state.until() == 0 ? "Confirmed" : "Held";
        return new View(key, state.version(), state.owner(), state.until(), state.queue(), status);
    }
}

@RestController
@RequestMapping("/api")
class Api {
    final Store store;

    Api(Store store) { this.store = store; }

    @PostMapping(value="/act", headers="X-Lab=local")
    Receipt act(@RequestBody Command c) { return store.act(c); }

    @PostMapping(value="/view", headers="X-Lab=local")
    View view(@RequestBody Slot s) { return store.view(s.key()); }

    @PostMapping(value="/day", headers="X-Lab=local")
    List<View> day(@RequestBody Day d) { return store.day(d); }
}
