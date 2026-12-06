package com.taglib.tag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.taglib.common.utils.PasswordUtil;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.address=127.0.0.1",
                "mybatis-plus.configuration.log-impl=org.apache.ibatis.logging.nologging.NoLoggingImpl"})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="TAGLIB_TEST_MYSQL_PORT", matches="[0-9]+")
class TagMysqlTest {
    static final String DB = "taglib_test_" + UUID.randomUUID().toString().replace("-", "");
    static final String BASE = "jdbc:mysql://127.0.0.1:" + System.getenv("TAGLIB_TEST_MYSQL_PORT") + "/";
    static final String OPTIONS = "?serverTimezone=UTC&allowPublicKeyRetrieval=true&useSSL=false&rewriteBatchedStatements=true";
    static final String USER = System.getenv().getOrDefault("TAGLIB_TEST_MYSQL_USER","root");
    static final String PASSWORD = System.getenv().getOrDefault("TAGLIB_TEST_MYSQL_PASSWORD","");
    static final String ROUTE = "/api/resources/10/tags";
    static final String OK = "OK", INVALID = "TAG_INVALID";
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc http;
    @Autowired ObjectMapper json;
    @LocalServerPort int port;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) throws Exception {
        try (Connection c = DriverManager.getConnection(BASE + OPTIONS,USER,PASSWORD);
             var stmt = c.createStatement()) {
            stmt.execute("CREATE DATABASE " + DB + " CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci");
            c.setCatalog(DB);
            String schema = Files.readString(Path.of("../db/schema.sql"));
            int start = schema.indexOf("CREATE TABLE user");
            ScriptUtils.executeSqlScript(c,new ByteArrayResource(schema.substring(start).getBytes(StandardCharsets.UTF_8)));
        }
        properties.add("spring.datasource.url", () -> BASE + DB + OPTIONS);
        properties.add("spring.datasource.username", () -> USER);
        properties.add("spring.datasource.password", () -> PASSWORD);
    }

    @AfterAll static void dropTestDatabase() throws Exception {
        try (var c = DriverManager.getConnection(BASE + OPTIONS,USER,PASSWORD); var stmt=c.createStatement()) {
            stmt.execute("DROP DATABASE IF EXISTS " + DB);
        }
    }

    @BeforeEach void fixtures() {
        jdbc.update("DELETE FROM resource_tag");
        jdbc.update("DELETE FROM tag");
        jdbc.update("DELETE FROM resource");
        jdbc.update("DELETE FROM user");
        jdbc.update("INSERT INTO user(user_id,username,password_hash,nickname) VALUES(1,'user_a','x','A'),(2,'user_b','x','B')");
        jdbc.update("INSERT INTO resource(resource_id,owner_id,title,material_type,visibility,status) VALUES(10,1,'R','NOTE','PUBLIC','ACTIVE'),(11,2,'S','NOTE','PUBLIC','ACTIVE')");
    }

    JsonNode call(long user, MockHttpServletRequestBuilder request) throws Exception {
        byte[] body = http.perform(request.sessionAttr("userId",user).contentType("application/json"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        JsonNode response = json.readTree(body);
        assertTrue(response.path("requestId").isTextual());
        return response;
    }

    JsonNode createTag(long user, String name, String scope) throws Exception {
        return call(user,post("/api/tags").content(json.writeValueAsBytes(
                Map.of("tagName",name,"scope",scope,"dimension","COURSE"))));
    }

    Set<Long> bound() {
        return Set.copyOf(jdbc.queryForList("SELECT tag_id FROM resource_tag WHERE resource_id=10",Long.class));
    }

    MockHttpServletRequestBuilder select(MockHttpServletRequestBuilder request, Long... ids) throws Exception {
        return request.content(json.writeValueAsBytes(Map.of("tagIds",ids)));
    }

    void seedTags(int count) {
        jdbc.batchUpdate("INSERT INTO tag(tag_id,tag_name,scope) VALUES(?,?,'PUBLIC')",
                LongStream.rangeClosed(1,count).boxed().toList(),500,
                (ps,id) -> { ps.setLong(1,id); ps.setString(2,"标签"+id); });
    }

    void expect(String code, JsonNode response) {
        assertEquals(code,response.path("code").asText(),response::toString);
    }

    @Test void fiveEndpointsWithLoginCookie() throws Exception {
        HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        jdbc.update("UPDATE user SET password_hash=? WHERE user_id=1",PasswordUtil.encode("WeekOne123"));
        request(client,"POST","/api/auth/login",Map.of("username","user_a","password","WeekOne123"));
        JsonNode tag = request(client,"POST","/api/tags",Map.of("tagName","考试","dimension","EXAM","scope","PRIVATE"));
        String id = tag.at("/data/tagId").textValue();
        assertEquals(id,request(client,"GET","/api/tags/mine",null).at("/data/0/tagId").textValue());
        request(client,"POST",ROUTE,Map.of("tagIds",List.of(id)));
        assertEquals(Set.of(Long.valueOf(id)),bound());
        request(client,"PUT",ROUTE,Map.of("tagIds",List.of(id)));
        request(client,"DELETE",ROUTE+"/"+id,null);
        assertTrue(bound().isEmpty());
    }

    private JsonNode request(HttpClient client, String method, String path, Object body) throws Exception {
        var payload = body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(body));
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path))
                .header("Content-Type","application/json").method(method,payload).build();
        var response = client.send(request,HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(200,response.statusCode());
        JsonNode result = json.readTree(response.body());
        expect(OK,result);
        return result;
    }

    @Test void creationUniquenessAndVisibility() throws Exception {
        JsonNode created = createTag(1,"　Ａ   Ｂ　","PUBLIC");
        expect(OK,created);
        assertTrue(created.at("/data/tagId").isTextual());
        expect(INVALID,createTag(2,"A B","PUBLIC"));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM tag WHERE tag_name='A B' AND creator_id=0",Integer.class));
        String a = createTag(1,"私有","PRIVATE").at("/data/tagId").textValue();
        String b = createTag(2,"私有","PRIVATE").at("/data/tagId").textValue();
        assertNotEquals(a,b);
        jdbc.update("INSERT INTO tag(tag_name,status,scope) VALUES('禁用','DISABLED','PUBLIC'),('合并','MERGED','PUBLIC')");
        for (long user : List.of(1L,2L)) {
            JsonNode list = call(user,get("/api/tags/mine"));
            expect(OK,list);
            Set<String> ids = new HashSet<>();
            list.path("data").forEach(tag -> ids.add(tag.path("tagId").textValue()));
            assertEquals(Set.of(created.at("/data/tagId").textValue(),user==1 ? a : b),ids);
        }
    }

    @Test void invalidInput() throws Exception {
        for (String body : List.of("{}", "{\"tagName\":\"  \",\"dimension\":\"COURSE\",\"scope\":\"PUBLIC\"}",
                "{\"tagName\":\"x\",\"dimension\":\"BAD\",\"scope\":\"PUBLIC\"}",
                "{\"tagName\":\"x\",\"dimension\":0,\"scope\":\"PUBLIC\"}",
                "{\"tagName\":\"x\",\"dimension\":\"YEAR\",\"scope\":\"BAD\"}")) {
            expect("PARAM_ERROR",call(1,post("/api/tags").content(body)));
        }
        seedTags(1);
        expect(OK,call(1,select(post(ROUTE),1L)));
        for (String body : List.of("{}", "{\"tagIds\":null}","{\"tagIds\":[\"bad\"]}")) {
            expect("PARAM_ERROR",call(1,put(ROUTE).content(body)));
        }
        expect("PARAM_ERROR",call(1,select(post(ROUTE))));
        assertEquals(Set.of(1L),bound());
    }

    @Test void appendReplaceAndClear() throws Exception {
        seedTags(3);
        for (int i=0;i<2;i++) {
            expect(OK,call(1,select(post(ROUTE),1L,2L,2L)));
            assertEquals(Set.of(1L,2L),bound());
        }
        expect(OK,call(1,select(put(ROUTE),2L,3L)));
        assertEquals(Set.of(2L,3L),bound());
        expect(OK,call(1,select(put(ROUTE))));
        assertEquals(Set.of(),bound());
        assertEquals(3,jdbc.queryForObject("SELECT COUNT(*) FROM tag",Integer.class));
    }

    @Test void rejectsInvalidSelectionsAtomically() throws Exception {
        seedTags(5);
        jdbc.update("UPDATE tag SET scope='PRIVATE', creator_id=2 WHERE tag_id=3");
        jdbc.update("UPDATE tag SET status='DISABLED' WHERE tag_id=4");
        jdbc.update("UPDATE tag SET status='MERGED' WHERE tag_id=5");
        expect(OK,call(1,select(post(ROUTE),1L)));
        for (long invalid : List.of(3L,4L,5L,6L)) {
            for (var request : List.of(post(ROUTE),put(ROUTE))) {
                expect(INVALID,call(1,select(request,2L,invalid)));
                assertEquals(Set.of(1L),bound());
            }
        }
    }

    @Test void ownershipAndSession() throws Exception {
        seedTags(2);
        expect(OK,call(1,select(post(ROUTE),1L)));
        http.perform(get("/api/tags/mine")).andExpect(status().isUnauthorized());
        for (var request : List.of(select(post(ROUTE),2L),select(put(ROUTE),2L),delete(ROUTE+"/1"))) {
            expect("RESOURCE_FORBIDDEN",call(2,request));
            assertEquals(Set.of(1L),bound());
        }
        jdbc.update("UPDATE resource SET deleted_at=NOW() WHERE resource_id=10");
        expect("RESOURCE_FORBIDDEN",call(1,delete(ROUTE+"/1")));
        assertEquals(Set.of(1L),bound());
    }

    @Test void limitAndConcurrentAppend() throws Exception {
        seedTags(21);
        Long[] first19 = LongStream.rangeClosed(1,19).boxed().toArray(Long[]::new);
        expect(OK,call(1,select(put(ROUTE),first19)));
        assertEquals(Set.of(OK,INVALID),race(() -> call(1,select(post(ROUTE),20L)),
                () -> call(1,select(post(ROUTE),21L))));
        assertEquals(20,bound().size());
        Long[] all = LongStream.rangeClosed(1,21).boxed().toArray(Long[]::new);
        expect(OK,call(1,select(put(ROUTE),Arrays.copyOf(all,20))));
        Set<Long> before = bound();
        expect(INVALID,call(1,select(put(ROUTE),all)));
        expect(INVALID,call(1,select(post(ROUTE),21L)));
        assertEquals(before,bound());
    }

    @Test void ownerCanReadAndEditHistoricalBindings() throws Exception {
        seedTags(3);
        expect(OK, call(1, select(post(ROUTE), 1L, 2L)));
        jdbc.update("UPDATE tag SET status='DISABLED' WHERE tag_id=1");

        JsonNode result = call(1, get(ROUTE));
        expect(OK, result);
        assertEquals("1", result.at("/data/0/tagId").textValue());
        assertEquals("DISABLED", result.at("/data/0/status").textValue());
        assertEquals("2", result.at("/data/1/tagId").textValue());
        expect("RESOURCE_FORBIDDEN", call(2, get(ROUTE)));

        expect(OK, call(1, select(put(ROUTE), 1L, 3L)));
        assertEquals(Set.of(1L, 3L), bound());
        expect(OK, call(1, select(put(ROUTE), 3L)));
        expect(INVALID, call(1, select(put(ROUTE), 1L, 3L)));
        assertEquals(Set.of(3L), bound());
    }

    @Test void unbindDisabledAndRepeat() throws Exception {
        seedTags(1);
        jdbc.update("INSERT INTO resource_tag(resource_id,tag_id) VALUES(10,1),(11,1)");
        jdbc.update("UPDATE tag SET status='DISABLED' WHERE tag_id=1");
        for(int i=0;i<2;i++) expect(OK,call(1,delete(ROUTE+"/1")));
        assertEquals(Set.of(),bound());
        assertEquals(1L,jdbc.queryForObject("SELECT tag_id FROM resource_tag WHERE resource_id=11",Long.class));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM tag",Integer.class));
    }

    @Test void rollbackWhenInsertFailsAfterDelete() throws Exception {
        seedTags(3);
        expect(OK,call(1,select(post(ROUTE),1L,2L)));
        jdbc.execute("CREATE TRIGGER fail_binding BEFORE INSERT ON resource_tag FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='rollback test'");
        try {
            http.perform(select(put(ROUTE),3L).sessionAttr("userId",1L).contentType("application/json"))
                    .andExpect(status().isInternalServerError());
            assertEquals(Set.of(1L,2L),bound());
        } finally {
            jdbc.execute("DROP TRIGGER fail_binding");
        }
    }

    Set<String> race(Callable<JsonNode> left, Callable<JsonNode> right) throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var start = new CyclicBarrier(2);
        try {
            List<Future<String>> results = new ArrayList<>();
            for (var work : List.of(left,right)) {
                results.add(pool.submit(() -> {
                    start.await(10,TimeUnit.SECONDS);
                    return work.call().path("code").asText();
                }));
            }
            return Set.of(results.get(0).get(15,TimeUnit.SECONDS),results.get(1).get(15,TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test void concurrentCreationAndCapacity() throws Exception {
        assertEquals(Set.of(OK,INVALID),race(() -> createTag(1,"同名","PUBLIC"),
                () -> createTag(2,"同名","PUBLIC")));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM tag",Integer.class));
        jdbc.update("DELETE FROM tag");
        seedTags(4999);
        assertEquals(Set.of(OK,INVALID),race(() -> createTag(1,"最后A","PUBLIC"),
                () -> createTag(2,"最后B","PUBLIC")));
        assertEquals(5000,jdbc.queryForObject("SELECT COUNT(*) FROM tag",Integer.class));
    }
}
