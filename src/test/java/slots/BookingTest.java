package slots;

import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

class BookingTest {
    static Slot slot(int hour){return new Slot("Avery","2099-01-10T"+hour+":00","UTC","Z");}
    static Command cmd(Slot slot,String name,String action,String id){return new Command(slot,name,action,id);}
    static final Instant start=Instant.parse("2030-01-01T00:00:00Z");
    static final String dir="test-"+UUID.randomUUID();
    static final AtomicLong seconds=new AtomicLong();
    static final Clock clock=new Clock(){
        public ZoneId getZone(){return ZoneOffset.UTC;}
        public Clock withZone(ZoneId zone){return Clock.fixed(instant(),zone);}
        public Instant instant(){return start.plusSeconds(seconds.get());}
    };
    static software.amazon.dynamodb.services.local.shared.access.AmazonDynamoDBLocal engine;
    static Store db;
    @BeforeAll static void open()throws Exception{
        engine=Main.open(dir);
        db=new Store(engine.dynamoDbClient(),clock);
    }
    @AfterAll static void close(){if(engine!=null)engine.shutdown();}
    @Test void dst(){
        String z="America/New_York";
        assertThrows(ResponseStatusException.class,()->new Slot("Kai","2030-03-10T02:30",z,"-05:00").key());
        var a=new Slot("Kai","2030-11-03T01:30",z,"-04:00");
        var b=new Slot("Kai",a.local(),z,"-05:00");
        assertNotEquals(a.key(),b.key());
        assertEquals(new Slot("Kai","2030-11-03T05:30","UTC","Z").key(),a.key());
    }
    @Test void staleVersion(){
        var s=slot(10);
        db.act(cmd(s,"Ana","hold","h"));
        var old=db.read(s.key());
        db.act(cmd(s,"Ana","confirm","c"));
        assertFalse(db.save(s.key(),old.version(),old.release(1)));
        assertEquals("Ana",db.read(s.key()).owner());
    }
    @Test void queue(){
        var s=slot(12);
        db.act(cmd(s,"Ana","hold","h"));
        db.act(cmd(s,"Bo","join","b"));
        db.act(cmd(s,"Cai","join","c"));
        assertThrows(ResponseStatusException.class,()->db.act(cmd(s,"Bo","confirm","x")));
        seconds.addAndGet(119);
        assertEquals("Ana",db.read(s.key()).owner());
        seconds.incrementAndGet();
        assertEquals("Bo",db.read(s.key()).owner());
        assertThrows(ResponseStatusException.class,()->db.act(cmd(s,"Ana","confirm","y")));
        db.act(cmd(s,"Bo","cancel","z"));
        assertEquals("Cai",db.read(s.key()).owner());
        seconds.addAndGet(120);
        assertNull(db.read(s.key()).owner());
    }
    @Test void replay(){
        var s=slot(13);
        var h=cmd(s,"Ana","hold","a");
        var receipt=db.act(h);
        db.act(cmd(s,"Ana","confirm","ok"));
        assertEquals(receipt,db.act(h));
        assertThrows(ResponseStatusException.class,()->db.act(cmd(s,"Ana","cancel","a")));
        assertEquals(2,db.read(s.key()).version());
    }
    @Test void taskShape() throws Exception{
        var t=JsonMapper.builder().build().readTree(Files.readString(Path.of("task.json")));
        for(var pair:Map.of("/networkMode","awsvpc","/cpu","512","/memory","1024","/requiresCompatibilities/0","FARGATE",
          "/containerDefinitions/0/portMappings/0/containerPort","8080","/containerDefinitions/0/environment/0/value","8080",
          "/containerDefinitions/0/essential","true","/containerDefinitions/0/image","example.invalid/booking:1.0").entrySet())
            assertEquals(pair.getValue(),t.at(pair.getKey()).asString());
    }
    @Test @EnabledIfSystemProperty(named="full",matches="true")
    void contention()throws Exception{
        var s=slot(15);
        var gate=new CountDownLatch(1);
        var winners=new AtomicInteger();
        try(var pool=Executors.newFixedThreadPool(16)){
            var futures=new ArrayList<Future<?>>();
            for(int i=0;i<48;i++){
                String name="Guest"+(char)('A'+i/24)+(char)('A'+i%24);
                futures.add(pool.submit(()->{
                    gate.await();
                    try{db.act(cmd(s,name,"hold",name));}
                    catch(ResponseStatusException e){assertEquals(409,e.getStatusCode().value());return null;}
                    db.act(cmd(s,name,"confirm",name+"ok"));
                    winners.incrementAndGet();
                    return null;
                }));
            }
            gate.countDown();
            for(var f:futures)f.get(45,TimeUnit.SECONDS);
        }
        assertEquals(1,winners.get());
        assertEquals(2,db.read(s.key()).version());
        assertEquals(0,db.read(s.key()).until());
    }
    @Test @EnabledIfSystemProperty(named="full",matches="true")
    void hot()throws Exception{
        var s=slot(16);
        db.act(cmd(s,"Amal","hold","a"));
        db.act(cmd(s,"Amal","confirm","b"));
        var key=s.key();
        var lines=new ArrayList<String>();
        lines.add("elapsed_ns");
        for(int i=-50;i<500;i++){
            long t=System.nanoTime();
            var state=db.read(key);
            long elapsed=System.nanoTime()-t;
            assertEquals("Amal",state.owner());
            if(i>=0)lines.add(""+elapsed);
        }
        Files.write(Path.of("target/hot.csv"),lines);
    }
    @Test void dayAcrossClockChanges() {
        var spring = db.day(new Day("Kai", "2030-03-10", "America/New_York"));
        assertEquals(46, spring.size());
        var s = new Slot("Kai", "2030-11-03T01:30", "America/New_York", "-04:00");
        db.act(cmd(s, "Ana", "hold", "fold"));
        var fall = db.day(new Day("Kai", "2030-11-03", "America/New_York"));
        assertEquals(50, fall.size());
        assertEquals(s.key(), fall.get(3).slot());
        assertEquals("Held", fall.get(3).status());
        assertEquals("Available", fall.get(5).status());
        assertEquals("Kai@2030-11-03T06:30:00Z", fall.get(5).slot());
        assertEquals(48, db.day(new Day("Kai", "2030-11-03", "Asia/Kolkata")).size());
        assertThrows(ResponseStatusException.class, () -> db.day(new Day("Kai","2031-02-29","UTC")));
        assertThrows(ResponseStatusException.class, () -> db.day(new Day("Bad","2030-02-28","UTC")));
    }

    @Test void staleScreenCannotCancelRebookedVisit() {
        var s = slot(17);
        var request = new Command(s, "Ana", "hold", "a", 0L);
        var first = db.act(request);
        db.act(cmd(s, "Ana", "cancel", "b"));
        db.act(cmd(s, "Ana", "hold", "c"));
        var stale = new Command(s, "Ana", "cancel", "d", first.version());
        var error = assertThrows(ResponseStatusException.class, () -> db.act(stale));
        assertEquals(409, error.getStatusCode().value());
        assertEquals(first, db.act(request));
        assertEquals(3, db.read(s.key()).version());
    }

    @Test void legacyCapacityDoesNotBlockRelease() {
        var s = slot(18);
        var receipts = new HashMap<String, Receipt>();
        for (int i=1; i<=512; i++) receipts.put("r"+i, new Receipt("Ana","hold","accepted",i));
        var legacy = new State(512, "Ana", 0, List.of("Bo"), receipts);
        assertTrue(db.save(s.key(), 0, legacy));
        var cancel = cmd(s, "Ana", "cancel", "cancel");
        var receipt = db.act(cancel);
        assertEquals(513, receipt.version());
        assertEquals("Bo", db.read(s.key()).owner());
        assertEquals(receipt, db.act(cancel));
        assertEquals(receipts.get("r1"), db.act(cmd(s, "Ana", "hold", "r1")));
    }

    @Test void noPromotionAfterStart() {
        var store = new Store(engine.dynamoDbClient(), Clock.fixed(start.minusSeconds(10), ZoneOffset.UTC));
        var s = new Slot("Kai", "2030-01-01T00:00", "UTC", "Z");
        store.act(cmd(s,"Ana","hold","h"));
        store.act(cmd(s,"Bo","join","q"));
        assertEquals(start.getEpochSecond(), store.read(s.key()).until());
        var past = db.view(s.key());
        assertEquals("Past", past.status());
        assertNull(past.owner());
        assertTrue(past.queue().isEmpty());
        assertThrows(ResponseStatusException.class, () -> db.act(cmd(s, "Bo", "confirm", "late")));
    }

    @Test @EnabledIfSystemProperty(named="full",matches="true")
    void concurrentReplayIsOneCommit() throws Exception {
        var s = slot(19);
        var c = new Command(s, "Ana", "hold", "same", 0L);
        try (var pool = Executors.newFixedThreadPool(8)) {
            var gate = new CountDownLatch(1);
            var tasks = new ArrayList<Future<Receipt>>();
            for (int i = 0; i < 16; i++) {
                tasks.add(pool.submit(() -> { gate.await(); return db.act(c); }));
            }
            gate.countDown();
            for (var task : tasks) assertEquals(1, task.get(30, TimeUnit.SECONDS).version());
        }
        assertEquals(1, db.read(s.key()).version());
    }
}
