package com.moagonggu.backend.order;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** Opt in only to a newly provisioned localhost test database, never DB_URL/Supabase. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EnabledIfEnvironmentVariable(named="MOAGONGGU_TEST_PG_URL",matches="jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/moagonggu_test_[a-z0-9_]+")
class PostgresProcedureTests {
    String url,user,password;
    org.springframework.context.ConfigurableApplicationContext context;
    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods=false)
    @org.springframework.boot.autoconfigure.EnableAutoConfiguration
    @org.springframework.boot.persistence.autoconfigure.EntityScan(basePackageClasses=com.moagonggu.backend.domain.GroupBuyOrder.class)
    @org.springframework.data.jpa.repository.config.EnableJpaRepositories(basePackageClasses=com.moagonggu.backend.repository.GroupBuyOrderRepository.class)
    @org.springframework.context.annotation.Import({OrderService.class,RefundService.class,RefundAccountCipher.class,com.moagonggu.backend.groupbuy.CurrentUserResolver.class,com.moagonggu.backend.groupbuy.RecruitmentState.class})
    static class DatabaseConfig{}
    record Fixture(UUID group,UUID leader,UUID participant,UUID order,List<UUID> products){}
    Connection connect() throws SQLException{return DriverManager.getConnection(url,user,password);}
    @BeforeAll void migrate() throws Exception {
        url=System.getenv("MOAGONGGU_TEST_PG_URL");user=System.getenv().getOrDefault("MOAGONGGU_TEST_PG_USER","pgtest");password=System.getenv().getOrDefault("MOAGONGGU_TEST_PG_PASSWORD","");
        boolean empty;try(var c=connect();var s=c.createStatement();var r=s.executeQuery("select to_regclass('public.orders')")){r.next();empty=r.getString(1)==null;}
        if(empty)Flyway.configure().dataSource(url,user,password).locations("classpath:db/migration").target("7").load().migrate();
        Fixture legacy=fixture("CANCELLED");
        Flyway.configure().dataSource(url,user,password).locations("classpath:db/migration").load().migrate();
        assertEquals("CANCELLED",status(legacy));assertEquals(2,scalar("select count(*) from order_items where order_id=?",legacy.order()));
        try(var c=connect();var s=c.createStatement()){s.execute(Files.readString(Path.of("src/test/resources/db/study/V10__cancel_pending_order_procedure.sql")));}
        byte[] key=new byte[32];new java.security.SecureRandom().nextBytes(key);
        context=new org.springframework.boot.builder.SpringApplicationBuilder(DatabaseConfig.class).web(org.springframework.boot.WebApplicationType.NONE).run(
            "--spring.config.name=postgres-study-only","--spring.datasource.url="+url,"--spring.datasource.username="+user,"--spring.datasource.password="+password,
            "--spring.jpa.hibernate.ddl-auto=validate","--spring.flyway.enabled=false","--spring.main.banner-mode=off","--logging.level.root=WARN",
            "--refunds.enabled=true","--refunds.account-key-base64="+Base64.getEncoder().encodeToString(key),"--refunds.account-key-id=integration-test");
    }
    @AfterAll void close(){if(context!=null)context.close();}
    Fixture fixture(String status) throws Exception {
        UUID group=UUID.randomUUID(),leader=UUID.randomUUID(),participant=UUID.randomUUID(),order=UUID.randomUUID();
        List<UUID> products=new ArrayList<>(List.of(UUID.randomUUID(),UUID.randomUUID()));products.sort(Comparator.comparing(UUID::toString));
        try(var c=connect()){
            c.setAutoCommit(false);
            for(UUID id:List.of(leader,participant))execute(c,"insert into users(id,display_name,status) values (?,'Test user','ACTIVE')",id);
            execute(c,"insert into group_buys(id,title,leader_id,status,recruitment_starts_at,recruitment_ends_at,type,bank_name,bank_account,bank_holder) values (?,'Test group',?,'RECRUITING',now()-interval '1 hour',now()+interval '1 hour','ORDER','Test bank','0000000000','Test holder')",group,leader);
            for(int index=0;index<2;index++)execute(c,"insert into products(id,group_buy_id,name,unit_price,stock_quantity,reserved_quantity) values (?,?,'Test product',10,10,?)",products.get(index),group,status.equals("CANCELLED")?0:index+2);
            execute(c,"insert into orders(id,group_buy_id,participant_id,status,total_amount,payment_deadline) values (?,?,?,?,50,now()+interval '1 hour')",order,group,participant,status);
            for(int index=0;index<2;index++)execute(c,"insert into order_items(id,order_id,product_id,quantity,unit_price) values (?,?,?,?,10)",UUID.randomUUID(),order,products.get(index),index+2);
            c.commit();
        }
        return new Fixture(group,leader,participant,order,products);
    }
    int execute(Connection c,String sql,Object...args)throws SQLException{
        try(var statement=c.prepareStatement(sql)){for(int i=0;i<args.length;i++)statement.setObject(i+1,args[i]);return statement.executeUpdate();}
    }
    long scalar(String sql,Object...args)throws SQLException{try(var c=connect();var s=c.prepareStatement(sql)){for(int i=0;i<args.length;i++)s.setObject(i+1,args[i]);try(var r=s.executeQuery()){assertTrue(r.next());return r.getLong(1);}}}
    String status(Fixture f)throws SQLException{try(var c=connect();var s=c.prepareStatement("select status from orders where id=?")){s.setObject(1,f.order());try(var r=s.executeQuery()){r.next();return r.getString(1);}}}
    long reserved(Fixture f)throws SQLException{return scalar("select sum(reserved_quantity) from products where group_buy_id=?",f.group());}
    void cancel(Connection c,Fixture f)throws SQLException{try(var s=c.prepareStatement("call moagonggu_study.cancel_pending_order(?,?,?)")){s.setObject(1,f.order());s.setObject(2,f.leader());s.setString(3,"Test cancellation");s.execute();}}

    @Test void procedureRepeatsWithoutDoubleReleaseAndKeepsHistory() throws Exception{
        var f=fixture("PENDING");try(var c=connect()){c.setAutoCommit(false);cancel(c,f);c.commit();cancel(c,f);c.commit();}
        assertEquals("CANCELLED",status(f));assertEquals(0,reserved(f));assertEquals(2,scalar("select count(*) from order_items where order_id=?",f.order()));
        assertEquals(1,scalar("select count(*) from orders where id=? and cancelled_at is not null and cancellation_reason='Test cancellation'",f.order()));
    }
    @Test void multiProductFailureRollsBackTheEarlierProduct() throws Exception{
        var f=fixture("PENDING");try(var c=connect()){execute(c,"update products set reserved_quantity=0 where id=?",f.products().get(1));c.setAutoCommit(false);SQLException failure=assertThrows(SQLException.class,()->cancel(c,f));assertEquals("23514",failure.getSQLState());c.rollback();}
        assertEquals("PENDING",status(f));assertEquals(2,reserved(f));
    }
    @Test void procedureObeysOuterTransactionRollbackAndOwnerChecks() throws Exception{
        var f=fixture("PENDING");try(var c=connect()){c.setAutoCommit(false);cancel(c,f);c.rollback();}
        assertEquals("PENDING",status(f));assertEquals(5,reserved(f));
        try(var c=connect();var s=c.prepareStatement("call moagonggu_study.cancel_pending_order(?,?,?)")){s.setObject(1,f.order());s.setObject(2,UUID.randomUUID());s.setString(3,"Test");assertEquals("42501",assertThrows(SQLException.class,s::execute).getSQLState());}
    }
    @Test void simultaneousProcedureCallsRestoreStockExactlyOnce() throws Exception{
        var f=fixture("PENDING");var start=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
        try{Callable<String> task=()->{try(var c=connect()){c.setAutoCommit(false);start.await();cancel(c,f);c.commit();return "OK";}};
            var first=pool.submit(task);var second=pool.submit(task);start.countDown();assertEquals("OK",first.get(15,TimeUnit.SECONDS));assertEquals("OK",second.get(15,TimeUnit.SECONDS));
        }finally{pool.shutdownNow();}
        assertEquals("CANCELLED",status(f));assertEquals(0,reserved(f));
    }
    @Test void paymentConfirmationAndProcedureCancellationSerializeOnOrderLock() throws Exception{
        for(int attempt=0;attempt<5;attempt++){
            var f=fixture("PENDING");var start=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
            try{
                var cancel=pool.submit(()->{try(var c=connect()){c.setAutoCommit(false);start.await();try{cancel(c,f);c.commit();return "OK";}catch(SQLException failure){c.rollback();return failure.getSQLState();}}});
                var confirm=pool.submit(()->{try(var c=connect()){c.setAutoCommit(false);start.await();try(var s=c.prepareStatement("select id from orders where id=? for update")){s.setObject(1,f.order());s.executeQuery().close();}int count=execute(c,"update orders set status='CONFIRMED' where id=? and status='PENDING' and payment_deadline>now()",f.order());c.commit();return count;}});
                start.countDown();String result=cancel.get(15,TimeUnit.SECONDS);int confirmed=confirm.get(15,TimeUnit.SECONDS);
                if(status(f).equals("CONFIRMED")){assertEquals("55000",result);assertEquals(1,confirmed);assertEquals(5,reserved(f));}
                else{assertEquals("OK",result);assertEquals(0,confirmed);assertEquals(0,reserved(f));}
            }finally{pool.shutdownNow();}
        }
    }
    @Test void partialUniqueIndexAllowsHistoryButRejectsConcurrentActiveOrders() throws Exception{
        var f=fixture("CANCELLED");var start=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
        try{Callable<String> task=()->{try(var c=connect()){c.setAutoCommit(false);start.await();try{execute(c,"insert into orders(id,group_buy_id,participant_id,status,total_amount,request_key) values (?,?,?,'PENDING',50,?)",UUID.randomUUID(),f.group(),f.participant(),UUID.randomUUID());c.commit();return "OK";}catch(SQLException failure){c.rollback();return failure.getSQLState();}}};
            var first=pool.submit(task);var second=pool.submit(task);start.countDown();var results=List.of(first.get(15,TimeUnit.SECONDS),second.get(15,TimeUnit.SECONDS));assertTrue(results.contains("OK"));assertTrue(results.contains("23505"));
        }finally{pool.shutdownNow();}
        assertEquals(1,scalar("select count(*) from orders where group_buy_id=? and participant_id=? and status<>'CANCELLED'",f.group(),f.participant()));assertEquals("CANCELLED",status(f));
    }
    @Test void requestKeyCannotBeReusedEvenAfterCancellation() throws Exception{
        var f=fixture("CANCELLED");UUID key=UUID.randomUUID();try(var c=connect()){
            execute(c,"update orders set request_key=? where id=?",key,f.order());
            assertEquals("23505",assertThrows(SQLException.class,()->execute(c,"insert into orders(id,group_buy_id,participant_id,status,total_amount,request_key) values (?,?,?,'PENDING',50,?)",UUID.randomUUID(),f.group(),f.participant(),key)).getSQLState());
        }
    }
    @Test void publicRoleCannotExecuteStudyProcedure() throws Exception{
        var f=fixture("PENDING");String role="study_untrusted_"+UUID.randomUUID().toString().replace("-","");
        try(var c=connect();var s=c.createStatement()){
            s.execute("create role "+role+" nologin");
            try{c.setAutoCommit(false);s.execute("set local role "+role);assertEquals("42501",assertThrows(SQLException.class,()->cancel(c,f)).getSQLState());c.rollback();}
            finally{c.setAutoCommit(true);s.execute("drop role "+role);}
        }
        assertEquals("PENDING",status(f));assertEquals(5,reserved(f));
    }
    record JavaFixture(UUID group,UUID product,org.springframework.security.core.Authentication participant,org.springframework.security.core.Authentication leader){}
    JavaFixture javaFixture(){
        var tx=new org.springframework.transaction.support.TransactionTemplate(context.getBean(org.springframework.transaction.PlatformTransactionManager.class));
        return tx.execute(status->{
            var users=context.getBean(com.moagonggu.backend.repository.UserRepository.class);var groups=context.getBean(com.moagonggu.backend.repository.GroupBuyRepository.class);var products=context.getBean(com.moagonggu.backend.repository.ProductRepository.class);
            var leader=new com.moagonggu.backend.domain.User(null,"Test host",null,com.moagonggu.backend.domain.enums.UserStatus.ACTIVE);leader.changeNickname("Test host");leader=users.save(leader);
            var participant=new com.moagonggu.backend.domain.User(null,"Test participant",null,com.moagonggu.backend.domain.enums.UserStatus.ACTIVE);participant.changeNickname("Test participant");participant=users.save(participant);
            var group=groups.save(new com.moagonggu.backend.domain.GroupBuy("Test JPA group",null,leader,com.moagonggu.backend.domain.enums.GroupBuyStatus.RECRUITING,java.time.Instant.now().minusSeconds(60),java.time.Instant.now().plusSeconds(3600),com.moagonggu.backend.domain.enums.GroupBuyType.ORDER));
            group.configureBank("TEST BANK","0000000000","TEST HOLDER",24);
            var product=products.save(new com.moagonggu.backend.domain.Product(group,"Test JPA product",null,java.math.BigDecimal.TEN,5,null));
            return new JavaFixture(group.getId(),product.getId(),new com.moagonggu.backend.auth.EmailAuthenticationToken(new com.moagonggu.backend.auth.MemberPrincipal(participant.getId(),"Test participant")),new com.moagonggu.backend.auth.EmailAuthenticationToken(new com.moagonggu.backend.auth.MemberPrincipal(leader.getId(),"Test host")));
        });
    }
    OrderDtos.CreateRequest javaRequest(JavaFixture f,UUID key){return new OrderDtos.CreateRequest(List.of(new OrderDtos.ItemRequest(f.product(),2)),"TEST ONLY","00000000000","00000","TEST ADDRESS",null,key);}
    @Test void realJavaTransactionsSerializeDuplicateAndReorderRequestsWithoutOverselling()throws Exception{
        var f=javaFixture();var service=context.getBean(OrderService.class);UUID key=UUID.randomUUID();var start=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
        UUID first;
        try{Callable<UUID> task=()->{start.await();return service.create(f.group(),javaRequest(f,key),f.participant()).id();};var a=pool.submit(task);var b=pool.submit(task);start.countDown();first=a.get(15,TimeUnit.SECONDS);assertEquals(first,b.get(15,TimeUnit.SECONDS));}finally{pool.shutdownNow();}
        assertEquals(2,scalar("select reserved_quantity from products where id=?",f.product()));
        service.cancel(first,f.participant());assertEquals(0,scalar("select reserved_quantity from products where id=?",f.product()));
        var reorderStart=new CountDownLatch(1);var reorderPool=Executors.newFixedThreadPool(2);
        try{Callable<UUID> task=()->{reorderStart.await();try{return service.create(f.group(),javaRequest(f,UUID.randomUUID()),f.participant()).id();}catch(org.springframework.web.server.ResponseStatusException conflict){assertEquals(409,conflict.getStatusCode().value());return null;}};
            var a=reorderPool.submit(task);var b=reorderPool.submit(task);reorderStart.countDown();UUID one=a.get(15,TimeUnit.SECONDS),two=b.get(15,TimeUnit.SECONDS);assertTrue((one==null)!=(two==null));
            assertNotEquals(first,one==null?two:one);
        }finally{reorderPool.shutdownNow();}
        assertEquals(2,service.findMine(f.participant()).size());assertEquals(2,scalar("select reserved_quantity from products where id=?",f.product()));
        assertEquals(com.moagonggu.backend.domain.enums.OrderStatus.CANCELLED,service.create(f.group(),javaRequest(f,key),f.participant()).status());
    }
    @Test void realRefundCompletionSerializesAndPersistsNoPlainAccount()throws Exception{
        var f=javaFixture();var orders=context.getBean(OrderService.class);var refunds=context.getBean(RefundService.class);
        UUID id=orders.create(f.group(),javaRequest(f,UUID.randomUUID()),f.participant()).id();orders.confirm(id,f.leader());
        refunds.create(id,new RefundService.Create("TEST BANK","0000000000","TEST HOLDER","Test refund"),f.participant());
        assertEquals(2,scalar("select reserved_quantity from products where id=?",f.product()));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->refunds.complete(id,new RefundService.Decision("Test",true),f.leader()));
        refunds.review(id,new RefundService.Review(new java.math.BigDecimal("20"),true),f.leader());
        var start=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
        try{Callable<Boolean> task=()->{start.await();try{refunds.complete(id,new RefundService.Decision("Manual test transfer acknowledged",true),f.leader());return true;}catch(org.springframework.web.server.ResponseStatusException conflict){assertEquals(409,conflict.getStatusCode().value());return false;}};
            var a=pool.submit(task);var b=pool.submit(task);start.countDown();assertNotEquals(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS));
        }finally{pool.shutdownNow();}
        assertEquals(0,scalar("select reserved_quantity from products where id=?",f.product()));assertEquals(com.moagonggu.backend.domain.RefundRequest.Status.COMPLETED,refunds.detail(id,f.participant()).refund().status());
        assertEquals(1,scalar("select count(*) from refund_requests where order_id=? and account_ciphertext is null and status='COMPLETED'",id));
    }
    @Test void refundRlsHidesAllRowsFromAnUntrustedDatabaseRoleEvenWithSelectGrant()throws Exception{
        var f=javaFixture();var orders=context.getBean(OrderService.class);var refunds=context.getBean(RefundService.class);
        UUID id=orders.create(f.group(),javaRequest(f,UUID.randomUUID()),f.participant()).id();orders.confirm(id,f.leader());
        refunds.create(id,new RefundService.Create("TEST BANK","0000000000","TEST HOLDER","RLS test"),f.participant());
        String role="refund_untrusted_"+UUID.randomUUID().toString().replace("-","");
        try(var c=connect();var s=c.createStatement()){
            s.execute("create role "+role+" nologin");s.execute("grant usage on schema public to "+role);s.execute("grant select on refund_requests to "+role);
            try{c.setAutoCommit(false);s.execute("set local role "+role);try(var result=s.executeQuery("select count(*) from refund_requests")){result.next();assertEquals(0,result.getLong(1));}c.rollback();}
            finally{c.setAutoCommit(true);s.execute("revoke select on refund_requests from "+role);s.execute("revoke usage on schema public from "+role);s.execute("drop role "+role);}
        }
    }
    @Test void lateRefundOfCancelledOrderNeverReleasesTheNewOrdersReservation()throws Exception{
        var f=javaFixture();var orders=context.getBean(OrderService.class);var refunds=context.getBean(RefundService.class);
        UUID original=orders.create(f.group(),javaRequest(f,UUID.randomUUID()),f.participant()).id();orders.cancel(original,f.participant());
        UUID reordered=orders.create(f.group(),javaRequest(f,UUID.randomUUID()),f.participant()).id();
        refunds.create(original,new RefundService.Create("TEST BANK","0000000000","TEST HOLDER","Late test deposit"),f.participant());
        refunds.review(original,new RefundService.Review(java.math.BigDecimal.TEN,true),f.leader());
        refunds.complete(original,new RefundService.Decision("Manual late deposit refund test",true),f.leader());
        assertEquals(2,scalar("select reserved_quantity from products where id=?",f.product()));assertEquals(reordered,orders.findMineForGroup(f.group(),f.participant()).orElseThrow().id());
    }
}
