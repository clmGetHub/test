package com.example.todo.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.todo.common.ApiJson;
import com.example.todo.entity.Todo;
import com.example.todo.mapper.TodoMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 通过真实的 HTTP 请求验证两个接口的行为。
 * <p>
 * 存储层用 MockBean 隔离：测试不连真实数据库。
 * id 与 created_at 由 mock 模拟数据库生成，断言都相对于"本次操作之前"的列表。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TodoControllerTest {

    private static final String JSON = "application/json";
    private static final String TODOS = "/api/todos";
    private static final String EMOJI = "😀";
    private static final Pattern CREATED_AT =
            Pattern.compile("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z$");

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper mapper = JsonMapper.builder().build();

    @LocalServerPort
    private int port;

    /** 内存中的测试替身：id 自增、created_at 固定，代表数据库生成的字段。 */
    @MockitoBean
    private TodoMapper todoMapper;

    private final Object storageLock = new Object();
    private long nextId = 1;
    private final java.util.List<Todo> stored = new java.util.ArrayList<>();

    /** 模拟数据库与 MyBatis-Plus：id 自增并回填到实体，读回时按 id 降序。 */
    private int insert(Todo entity) {
        synchronized (storageLock) {
            entity.setId(nextId++);
            if (entity.getCompleted() == null) {
                entity.setCompleted(Boolean.FALSE);
            }
            if (entity.getCreatedAt() == null) {
                entity.setCreatedAt(java.time.OffsetDateTime.parse("2026-12-17T07:30:00.480Z"));
            }
            stored.add(0, entity);
            return 1;
        }
    }

    private java.util.List<Todo> snapshot() {
        synchronized (storageLock) {
            return stored.stream()
                    .sorted(java.util.Comparator.comparing(Todo::getId).reversed())
                    .map(this::copy)
                    .toList();
        }
    }

    private Todo copy(Todo t) {
        return new Todo(t.getId(), t.getTitle(), t.getBody(), t.getCompleted(), t.getCreatedAt());
    }

    private Todo selectById(Long id) {
        synchronized (storageLock) {
            return stored.stream().filter(t -> t.getId().equals(id)).findFirst().map(this::copy).orElse(null);
        }
    }

    /**
     * 模拟 MyBatis-Plus update(null, wrapper)：按 wrapper 的 set 子句更新。
     * 用 getSqlSet() 和 paramNameValuePairs 还原 SET 的列与值，能区分"没 set 该列"与"set 成 null"，
     * 从而覆盖 PATCH body:null 必须真正清空的回归点。
     */
    private int update(com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<Todo> wrapper) {
        synchronized (storageLock) {
            // wrapper 的 WHERE 条件里带 id
            Long id = null;
            String where = wrapper.getSqlSegment();
            java.util.regex.Matcher idMatcher = java.util.regex.Pattern
                    .compile("id=#\\{ew\\.paramNameValuePairs\\.(MPGENVAL\\d+)\\}" +
                            "|id = #\\{ew\\.paramNameValuePairs\\.(MPGENVAL\\d+)\\}")
                    .matcher(where == null ? "" : where);
            if (idMatcher.find()) {
                String key = idMatcher.group(1) != null ? idMatcher.group(1) : idMatcher.group(2);
                Object value = wrapper.getParamNameValuePairs().get(key);
                if (value instanceof Long longValue) {
                    id = longValue;
                }
            }
            if (id == null) {
                return 0;
            }
            java.util.Map<String, Object> sets = parseSqlSet(wrapper.getSqlSet(), wrapper.getParamNameValuePairs());
            for (Todo t : stored) {
                if (t.getId().equals(id)) {
                    if (sets.containsKey("title")) {
                        t.setTitle((String) sets.get("title"));
                    }
                    if (sets.containsKey("body")) {
                        t.setBody((String) sets.get("body"));
                    }
                    if (sets.containsKey("completed")) {
                        t.setCompleted((Boolean) sets.get("completed"));
                    }
                    return 1;
                }
            }
            return 0;
        }
    }

    /** 把 getSqlSet() 形如 "title=#{ew.paramNameValuePairs.MPGENVAL1},body=#{...}" 解析成列 -> 值。 */
    private static java.util.Map<String, Object> parseSqlSet(String sqlSet,
            java.util.Map<String, Object> params) {
        java.util.Map<String, Object> result = new java.util.LinkedHashMap<>();
        if (sqlSet == null || sqlSet.isEmpty()) {
            return result;
        }
        for (String pair : sqlSet.split(",")) {
            String[] parts = pair.split("=", 2);
            if (parts.length != 2) {
                continue;
            }
            String column = parts[0].trim();
            String placeholder = parts[1].trim();
            java.util.regex.Matcher matcher =
                    java.util.regex.Pattern.compile("MPGENVAL\\d+").matcher(placeholder);
            if (!matcher.find()) {
                continue;
            }
            String key = matcher.group();
            Object value;
            if (params.containsKey(key)) {
                value = params.get(key);
            } else {
                // getSqlSet() 里常是 #{ew.paramNameValuePairs.MPGENVAL1}，params 的 key 可能带前缀。
                value = params.entrySet().stream()
                        .filter(e -> e.getKey().endsWith(key))
                        .map(java.util.Map.Entry::getValue)
                        .findFirst().orElse(null);
            }
            result.put(column, value);
        }
        return result;
    }

    /** 模拟数据库 DELETE：返回受影响行数。 */
    private int removeById(Long id) {
        synchronized (storageLock) {
            boolean removed = stored.removeIf(t -> t.getId().equals(id));
            return removed ? 1 : 0;
        }
    }

    /** 在测试开始前统一配置 mock，避免并发请求里多个线程同时改 stub。 */
    @org.junit.jupiter.api.BeforeEach
    void setUpStorageMock() {
        org.mockito.Mockito.reset(todoMapper);
        org.mockito.Mockito.when(todoMapper.insert(org.mockito.ArgumentMatchers.any(Todo.class)))
                .thenAnswer(invocation -> insert(invocation.getArgument(0, Todo.class)));
        org.mockito.Mockito.when(todoMapper.selectById(org.mockito.ArgumentMatchers.anyLong()))
                .thenAnswer(invocation -> selectById(invocation.getArgument(0, Long.class)));
        org.mockito.Mockito.when(todoMapper.selectList(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(invocation -> snapshot());
        org.mockito.Mockito.when(todoMapper.deleteById(org.mockito.ArgumentMatchers.anyLong()))
                .thenAnswer(invocation -> removeById(invocation.getArgument(0, Long.class)));
        registerUpdateStub();
    }

    private void registerUpdateStub() {
        org.mockito.Mockito.when(todoMapper.update(org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.any(com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper.class)))
                .thenAnswer(invocation -> update(
                        (com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<Todo>) invocation.getArgument(1)));
    }

    // ---------- 列表 ----------

    @Test
    void listReturnsTodosInDescendingIdOrder() throws Exception {
        postTitle("第一条");
        postTitle("第二条");
        postTitle("第三条");

        HttpResponse<String> response = get(TODOS);

        assertThat(response.statusCode()).isEqualTo(200);
        assertJsonContentType(response);
        JsonNode list = mapper.readTree(response.body());
        assertThat(list.isArray()).isTrue();
        List<Long> ids = ids(list);
        assertThat(ids).isSortedAccordingTo((a, b) -> Long.compare(b, a));
        assertThat(list.get(0).get("title").asString()).isEqualTo("第三条");
        assertThat(list.get(1).get("title").asString()).isEqualTo("第二条");
        assertThat(list.get(2).get("title").asString()).isEqualTo("第一条");
        for (JsonNode todo : list) {
            assertTodoShape(todo);
        }
    }

    @Test
    void createReturns201WithTheNewTodoAtTheTopOfTheList() throws Exception {
        long previousMaxId = ids(mapper.readTree(get(TODOS).body())).stream()
                .mapToLong(Long::longValue).max().orElse(0L);

        HttpResponse<String> created = postTitle("买牛奶");

        assertThat(created.statusCode()).isEqualTo(201);
        assertJsonContentType(created);
        JsonNode todo = mapper.readTree(created.body());
        assertTodoShape(todo);
        assertThat(todo.get("id").longValue()).isEqualTo(previousMaxId + 1);
        assertThat(todo.get("title").asString()).isEqualTo("买牛奶");
        assertThat(todo.get("createdAt").asString()).matches(CREATED_AT);

        JsonNode list = mapper.readTree(get(TODOS).body());
        assertThat(list.get(0).get("id").longValue()).isEqualTo(previousMaxId + 1);
        assertThat(list.get(0).get("title").asString()).isEqualTo("买牛奶");
    }

    @Test
    void createdAtComesFromTheStorageLayer() throws Exception {
        // created_at 现在是数据库生成的（测试替身里固定为这个时间点），不是应用时钟。
        HttpResponse<String> created = postTitle("对时");

        String createdAt = mapper.readTree(created.body()).get("createdAt").asString();
        assertThat(createdAt).matches(CREATED_AT);
        assertThat(createdAt).isEqualTo("2026-12-17T07:30:00.480Z");
    }

    // ---------- title 校验 ----------

    @Test
    void createStoresTheTitleWithoutSurroundingWhitespace() throws Exception {
        JsonNode todo = mapper.readTree(postTitle("  \t 买牛奶 \n ").body());

        assertThat(todo.get("title").asString()).isEqualTo("买牛奶");
    }

    @Test
    void createTrimsWhitespaceTheWayJavaScriptDoes() throws Exception {
        // U+00A0、U+FEFF、U+2028、U+2029 在 JS 的 trim 字符集里。
        String surrounded = " ﻿  买牛奶  ﻿ ";

        JsonNode todo = mapper.readTree(postTitle(surrounded).body());

        assertThat(todo.get("title").asString()).isEqualTo("买牛奶");
    }

    @Test
    void createDoesNotTrimCharactersOutsideTheJavaScriptWhitespaceSet() throws Exception {
        // U+001C–U+001F 不在 JS 的 trim 字符集里，不应被去掉。
        String title = "\u001C\u001D\u001E\u001F";

        HttpResponse<String> created = postTitle(title);

        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(mapper.readTree(created.body()).get("title").asString()).isEqualTo(title);
    }

    @ParameterizedTest
    @ValueSource(strings = { "", " ", "   ", "\t", "\n", "\r\n", " \t\r\n ",
            " ", "﻿", "  " })
    void createRejectsBlankTitle(String title) throws Exception {
        assertRejectedWithoutAdding(INVALID_TITLE, () -> postTitle(title));
    }

    @Test
    void createAcceptsTitleOf200CodePointsAndRejects201() throws Exception {
        postTitle("a".repeat(200));

        assertRejectedWithoutAdding(INVALID_TITLE, () -> postTitle("a".repeat(201)));
    }

    @Test
    void createCountsLengthByCodePointNotByUtf16Unit() throws Exception {
        // 每个表情是 1 个码点、2 个 UTF-16 单元。
        HttpResponse<String> created = postTitle(EMOJI.repeat(200));
        assertThat(created.statusCode()).isEqualTo(201);

        assertRejectedWithoutAdding(INVALID_TITLE, () -> postTitle(EMOJI.repeat(201)));
    }

    @Test
    void createRejectsTitleThatIsTooLongAfterTrimming() throws Exception {
        // U+001C 不算空白，不会被去掉，所以去空白后是 201 个码点。
        assertRejectedWithoutAdding(INVALID_TITLE, () -> postTitle("\u001C" + "a".repeat(200)));
    }

    @ParameterizedTest
    @ValueSource(strings = { "{}", "{\"title\":null}", "{\"title\":123}", "{\"title\":true}",
            "{\"title\":[\"买牛奶\"]}", "{\"title\":{\"text\":\"买牛奶\"}}", "[]", "\"买牛奶\"", "null" })
    void createRejectsMissingOrNonStringTitle(String body) throws Exception {
        assertRejectedWithoutAdding(INVALID_TITLE, () -> post(JSON, body));
    }

    @Test
    void createIgnoresUnknownFields() throws Exception {
        String body = "{\"title\":\"寄快递\",\"id\":999,\"done\":false,\"extra\":{\"a\":[1,2]}}";

        HttpResponse<String> created = post(JSON, body);

        assertThat(created.statusCode()).isEqualTo(201);
        JsonNode todo = mapper.readTree(created.body());
        assertTodoShape(todo);
        assertThat(todo.get("id").longValue()).isNotEqualTo(999);
        assertThat(todo.get("title").asString()).isEqualTo("寄快递");
    }

    // ---------- 请求体与 Content-Type ----------

    @ParameterizedTest
    @ValueSource(strings = { "{", "", "{\"title\":}", "{\"title\":\"a\"", "title=买牛奶",
            "{\"title\":\"a\"} {\"title\":\"b\"}", "{\"title\":\"a\"},", "{'title':'a'}" })
    void createRejectsInvalidJson(String body) throws Exception {
        assertRejectedWithoutAdding(INVALID_JSON, () -> post(JSON, body));
    }

    @ParameterizedTest
    @ValueSource(strings = { "text/plain", "application/x-www-form-urlencoded", "application/xml",
            "application/jsonx", "application/vnd.api+json", "not a media type", "" })
    void createRejectsContentTypeThatIsNotApplicationJson(String contentType) throws Exception {
        assertRejectedWithoutAdding(INVALID_JSON, () -> post(contentType, "{\"title\":\"买牛奶\"}"));
    }

    @Test
    void createRejectsRequestWithoutContentType() throws Exception {
        assertRejectedWithoutAdding(INVALID_JSON, () -> post(null, "{\"title\":\"买牛奶\"}"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "application/json", "application/json; charset=utf-8",
            "application/json;charset=UTF-8", "APPLICATION/JSON" })
    void createAcceptsApplicationJsonContentType(String contentType) throws Exception {
        HttpResponse<String> created = post(contentType, "{\"title\":\"买牛奶\"}");

        assertThat(created.statusCode()).isEqualTo(201);
    }

    // ---------- 404 ----------

    @ParameterizedTest
    @ValueSource(strings = { "/api/todos/1", "/api/todos/", "/api/todo", "/api", "/", "/api/todos/1/2",
            "/API/TODOS" })
    void unknownPathReturns404NotFound(String path) throws Exception {
        assertNotFound(get(path));
        assertNotFound(post(JSON, "{\"title\":\"买牛奶\"}", path));
    }

    @ParameterizedTest
    @ValueSource(strings = { "PUT", "PATCH", "OPTIONS", "TRACE" })
    void unsupportedMethodReturns404NotFound(String method) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url(TODOS)))
                .method(method, HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> response =
                http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        assertNotFound(response);
    }

    // ---------- body ----------

    @Test
    void createWithBodyReturnsBodyAndWithoutBodyReturnsNull() throws Exception {
        HttpResponse<String> withBody = postTitle("买牛奶", "  去楼下超市  ");
        assertThat(withBody.statusCode()).isEqualTo(201);
        assertThat(mapper.readTree(withBody.body()).get("body").asString()).isEqualTo("去楼下超市");

        HttpResponse<String> withoutBody = postTitle("寄快递");
        assertThat(withoutBody.statusCode()).isEqualTo(201);
        JsonNode body = mapper.readTree(withoutBody.body()).get("body");
        assertThat(body.isNull()).isTrue();
    }

    @Test
    void postIgnoresCompletedAndAcceptsExplicitNullBody() throws Exception {
        HttpResponse<String> created = post(JSON, "{\"title\":\"买牛奶\",\"body\":null,\"completed\":true}");

        assertThat(created.statusCode()).isEqualTo(201);
        JsonNode todo = mapper.readTree(created.body());
        assertThat(todo.get("body").isNull()).isTrue();
        assertThat(todo.get("completed").asBoolean()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = { "\"body\":123", "\"body\":true", "\"body\":[]", "\"body\":{}" })
    void createWithNonStringBodyReturns400InvalidBody(String bodyField) throws Exception {
        assertRejectedWithoutAdding("INVALID_BODY",
                () -> post(JSON, "{\"title\":\"买牛奶\"," + bodyField + "}"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "   ", "\t\n", " " })
    void createWithBlankBodyReturns400InvalidBody(String body) throws Exception {
        assertRejectedWithoutAdding("INVALID_BODY", () -> postTitle("买牛奶", body));
    }

    @Test
    void createWithTooLongBodyReturns400InvalidBody() throws Exception {
        assertRejectedWithoutAdding("INVALID_BODY", () -> postTitle("买牛奶", "a".repeat(2001)));
    }

    @Test
    void createAcceptsBodyOf2000CodePoints() throws Exception {
        HttpResponse<String> created = postTitle("买牛奶", "a".repeat(2000));
        assertThat(created.statusCode()).isEqualTo(201);
    }

    // ---------- 删除 ----------

    @Test
    void deleteReturns204WithNoBodyAndRemovesTheTodoFromTheList() throws Exception {
        HttpResponse<String> created = postTitle("寄快递");
        long id = mapper.readTree(created.body()).get("id").longValue();

        HttpResponse<String> response = delete(TODOS + "/" + id);

        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(response.body()).isEmpty();
        assertThat(response.headers().firstValue("Content-Type")).isEmpty();

        List<Long> ids = ids(mapper.readTree(get(TODOS).body()));
        assertThat(ids).doesNotContain(id);
    }

    @Test
    void deleteDoesNotReuseIdsForSubsequentCreates() throws Exception {
        HttpResponse<String> created = postTitle("寄快递");
        long id = mapper.readTree(created.body()).get("id").longValue();
        assertThat(delete(TODOS + "/" + id).statusCode()).isEqualTo(204);

        HttpResponse<String> recreated = postTitle("再寄一次");

        assertThat(recreated.statusCode()).isEqualTo(201);
        assertThat(mapper.readTree(recreated.body()).get("id").longValue()).isGreaterThan(id);
        assertThat(ids(mapper.readTree(get(TODOS).body()))).doesNotContain(id);
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "-1", "abc", "1.5", "%201", "1%20", "0x10", "99999999999999999999", "" })
    void deleteWithInvalidOrUnknownIdReturns404TodoNotFound(String id) throws Exception {
        List<Long> before = ids(mapper.readTree(get(TODOS).body()));

        HttpResponse<String> response = delete(TODOS + "/" + id);

        assertThat(response.statusCode()).isEqualTo(404);
        assertError(response, "TODO_NOT_FOUND");
        assertThat(ids(mapper.readTree(get(TODOS).body()))).isEqualTo(before);
    }

    @Test
    void deleteOfExistingButAlreadyDeletedIdReturns404TodoNotFound() throws Exception {
        HttpResponse<String> created = postTitle("寄快递");
        long id = mapper.readTree(created.body()).get("id").longValue();
        assertThat(delete(TODOS + "/" + id).statusCode()).isEqualTo(204);

        HttpResponse<String> response = delete(TODOS + "/" + id);

        assertThat(response.statusCode()).isEqualTo(404);
        assertError(response, "TODO_NOT_FOUND");
    }

    @Test
    void deleteIsIdempotentOnlyUntilTheTodoIsGone() throws Exception {
        // 已删除后再删同一个 id 是 TODO_NOT_FOUND（上一条已覆盖）；
        // 这里补一个"删除不影响其他条目"的用例。
        HttpResponse<String> first = postTitle("第一条");
        HttpResponse<String> second = postTitle("第二条");
        long firstId = mapper.readTree(first.body()).get("id").longValue();
        long secondId = mapper.readTree(second.body()).get("id").longValue();

        assertThat(delete(TODOS + "/" + firstId).statusCode()).isEqualTo(204);

        List<Long> after = ids(mapper.readTree(get(TODOS).body()));
        assertThat(after).doesNotContain(firstId);
        assertThat(after).contains(secondId);
    }

    // ---------- 更新 ----------

    @Test
    void patchUpdatesTitleAndKeepsCompletedIdAndCreatedAt() throws Exception {
        HttpResponse<String> created = postTitle("买牛奶");
        JsonNode original = mapper.readTree(created.body());
        long id = original.get("id").longValue();

        HttpResponse<String> response = patch(TODOS + "/" + id, "{\"title\":\"  买两瓶牛奶 \"}");

        assertThat(response.statusCode()).isEqualTo(200);
        assertJsonContentType(response);
        JsonNode updated = mapper.readTree(response.body());
        assertTodoShape(updated);
        assertThat(updated.get("id").longValue()).isEqualTo(id);
        assertThat(updated.get("title").asString()).isEqualTo("买两瓶牛奶");
        assertThat(updated.get("completed").asBoolean()).isFalse();
        assertThat(updated.get("createdAt").asString()).isEqualTo(original.get("createdAt").asString());
    }

    @Test
    void patchUpdatesCompletedOnlyAndKeepsTitle() throws Exception {
        HttpResponse<String> created = postTitle("买牛奶");
        JsonNode original = mapper.readTree(created.body());

        HttpResponse<String> response =
                patch(TODOS + "/" + original.get("id").asString(), "{\"completed\":true}");

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode updated = mapper.readTree(response.body());
        assertThat(updated.get("title").asString()).isEqualTo("买牛奶");
        assertThat(updated.get("completed").asBoolean()).isTrue();
        assertThat(updated.get("createdAt").asString()).isEqualTo(original.get("createdAt").asString());
    }

    @Test
    void patchUpdatesBothFieldsAtOnce() throws Exception {
        HttpResponse<String> created = postTitle("买牛奶");
        long id = mapper.readTree(created.body()).get("id").longValue();

        HttpResponse<String> response =
                patch(TODOS + "/" + id, "{\"title\":\"寄快递\",\"completed\":true}");

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode updated = mapper.readTree(response.body());
        assertThat(updated.get("title").asString()).isEqualTo("寄快递");
        assertThat(updated.get("completed").asBoolean()).isTrue();
    }

    @Test
    void patchResultAppearsInTheListAndIgnoresUnknownFields() throws Exception {
        HttpResponse<String> created = postTitle("买牛奶");
        long id = mapper.readTree(created.body()).get("id").longValue();

        HttpResponse<String> patched = patch(TODOS + "/" + id, "{\"completed\":true,\"id\":999,\"extra\":1}");
        assertThat(patched.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(patched.body()).get("completed").asBoolean()).isTrue();

        JsonNode list = mapper.readTree(get(TODOS).body());
        JsonNode updated = list.get(0);
        assertThat(updated.get("id").longValue()).isEqualTo(id);
        assertThat(updated.get("completed").asBoolean()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = { "{}", "{\"id\":999}", "{\"extra\":true}" })
    void patchWithNoTitleOrCompletedReturns400EmptyPatch(String body) throws Exception {
        HttpResponse<String> created = postTitle("买牛奶");
        long id = mapper.readTree(created.body()).get("id").longValue();
        JsonNode before = mapper.readTree(get(TODOS).body());

        HttpResponse<String> response = patch(TODOS + "/" + id, body);

        assertThat(response.statusCode()).isEqualTo(400);
        assertError(response, "EMPTY_PATCH");
        assertThat(mapper.readTree(get(TODOS).body())).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = { "{\"completed\":\"yes\"}", "{\"completed\":1}", "{\"completed\":null}" })
    void patchWithNonBooleanCompletedReturns400InvalidJson(String body) throws Exception {
        HttpResponse<String> created = postTitle("买牛奶");
        long id = mapper.readTree(created.body()).get("id").longValue();

        HttpResponse<String> response = patch(TODOS + "/" + id, body);

        assertThat(response.statusCode()).isEqualTo(400);
        assertError(response, "INVALID_JSON");
    }

    @ParameterizedTest
    @ValueSource(strings = { "{\"title\":\"\"}", "{\"title\":123}" })
    void patchWithInvalidTitleReturns400InvalidTitle(String body) throws Exception {
        HttpResponse<String> created = postTitle("买牛奶");
        long id = mapper.readTree(created.body()).get("id").longValue();

        HttpResponse<String> response = patch(TODOS + "/" + id, body);

        assertThat(response.statusCode()).isEqualTo(400);
        assertError(response, "INVALID_TITLE");
    }

    @Test
    void patchBodyUpdatesDetailAndKeepsIdCreatedAt() throws Exception {
        HttpResponse<String> created = postTitle("买牛奶");
        JsonNode original = mapper.readTree(created.body());
        long id = original.get("id").longValue();
        String createdAt = original.get("createdAt").asString();

        HttpResponse<String> response = patch(TODOS + "/" + id, "{\"body\":\"  去楼下超市  \"}");

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode updated = mapper.readTree(response.body());
        assertThat(updated.get("id").longValue()).isEqualTo(id);
        assertThat(updated.get("createdAt").asString()).isEqualTo(createdAt);
        assertThat(updated.get("title").asString()).isEqualTo("买牛奶");
        assertThat(updated.get("body").asString()).isEqualTo("去楼下超市");
        assertThat(updated.get("completed").asBoolean()).isFalse();
    }

    @Test
    void patchBodyNullClearsTheDetail() throws Exception {
        HttpResponse<String> created = postTitle("买牛奶", "旧详情");
        long id = mapper.readTree(created.body()).get("id").longValue();

        HttpResponse<String> response = patch(TODOS + "/" + id, "{\"body\":null}");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(response.body()).get("body").isNull()).isTrue();
        // 列表是最新状态；删除单条接口另有用例覆盖
    }

    @Test
    void patchUpdatesMultipleFieldsAtOnce() throws Exception {
        HttpResponse<String> created = postTitle("买牛奶", "旧详情");
        long id = mapper.readTree(created.body()).get("id").longValue();

        HttpResponse<String> response = patch(TODOS + "/" + id,
                "{\"title\":\"买两瓶牛奶\",\"body\":\"促销\",\"completed\":true}");

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode updated = mapper.readTree(response.body());
        assertThat(updated.get("title").asString()).isEqualTo("买两瓶牛奶");
        assertThat(updated.get("body").asString()).isEqualTo("促销");
        assertThat(updated.get("completed").asBoolean()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = { "{\"body\":123}", "{\"body\":true}", "{\"body\":[]}" })
    void patchWithNonStringBodyReturns400InvalidBody(String body) throws Exception {
        HttpResponse<String> created = postTitle("买牛奶");
        long id = mapper.readTree(created.body()).get("id").longValue();

        HttpResponse<String> response = patch(TODOS + "/" + id, body);

        assertThat(response.statusCode()).isEqualTo(400);
        assertError(response, "INVALID_BODY");
    }

    @ParameterizedTest
    @ValueSource(strings = { "{\"body\":\"\"}", "{\"body\":\"   \"}" })
    void patchWithBlankBodyReturns400InvalidBody(String body) throws Exception {
        HttpResponse<String> created = postTitle("买牛奶");
        long id = mapper.readTree(created.body()).get("id").longValue();

        HttpResponse<String> response = patch(TODOS + "/" + id, body);

        assertThat(response.statusCode()).isEqualTo(400);
        assertError(response, "INVALID_BODY");
    }

    @Test
    void patchWithTooLongBodyReturns400InvalidBody() throws Exception {
        HttpResponse<String> created = postTitle("买牛奶");
        long id = mapper.readTree(created.body()).get("id").longValue();

        HttpResponse<String> response = patch(TODOS + "/" + id,
                "{\"body\":\"" + "a".repeat(2001) + "\"}");

        assertThat(response.statusCode()).isEqualTo(400);
        assertError(response, "INVALID_BODY");
    }

    @Test
    void patchWithInvalidJsonOrWrongContentTypeReturns400InvalidJson() throws Exception {
        HttpResponse<String> created = postTitle("买牛奶");
        String path = TODOS + "/" + mapper.readTree(created.body()).get("id").asString();

        HttpResponse<String> badJson = patch(path, "{");
        assertThat(badJson.statusCode()).isEqualTo(400);
        assertError(badJson, "INVALID_JSON");

        HttpRequest request = HttpRequest.newBuilder(URI.create(url(path)))
                .header("Content-Type", "text/plain")
                .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"completed\":true}"))
                .build();
        HttpResponse<String> badContentType =
                http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(badContentType.statusCode()).isEqualTo(400);
        assertError(badContentType, "INVALID_JSON");
    }

    @Test
    void patchWithTooLongTitleReturns400InvalidTitle() throws Exception {
        HttpResponse<String> created = postTitle("买牛奶");
        long id = mapper.readTree(created.body()).get("id").longValue();

        HttpResponse<String> response = patch(TODOS + "/" + id,
                "{\"title\":\"" + "a".repeat(201) + "\"}");

        assertThat(response.statusCode()).isEqualTo(400);
        assertError(response, "INVALID_TITLE");
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "-1", "abc", "99999999999999999999" })
    void patchWithInvalidIdReturns404TodoNotFound(String id) throws Exception {
        HttpResponse<String> response = patch(TODOS + "/" + id, "{\"completed\":true}");

        assertThat(response.statusCode()).isEqualTo(404);
        assertError(response, "TODO_NOT_FOUND");
    }

    @Test
    void patchOfDeletedOrUnknownIdReturns404TodoNotFound() throws Exception {
        HttpResponse<String> created = postTitle("买牛奶");
        long id = mapper.readTree(created.body()).get("id").longValue();
        assertThat(delete(TODOS + "/" + id).statusCode()).isEqualTo(204);

        HttpResponse<String> response = patch(TODOS + "/" + id, "{\"completed\":true}");

        assertThat(response.statusCode()).isEqualTo(404);
        assertError(response, "TODO_NOT_FOUND");
    }

    // ---------- 并发 ----------

    @Test
    void concurrentCreatesGetUniqueIdsAndNoneIsLost() throws Exception {
        int count = 60;
        List<Long> before = ids(mapper.readTree(get(TODOS).body()));

        List<Long> createdIds = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(16)) {
            List<Callable<HttpResponse<String>>> tasks = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int index = i;
                tasks.add(() -> postTitle("并发 " + index));
            }
            for (Future<HttpResponse<String>> future : executor.invokeAll(tasks)) {
                HttpResponse<String> response = future.get();
                assertThat(response.statusCode()).isEqualTo(201);
                createdIds.add(mapper.readTree(response.body()).get("id").longValue());
            }
        }

        Set<Long> unique = new HashSet<>(createdIds);
        assertThat(unique).hasSize(count);
        List<Long> after = ids(mapper.readTree(get(TODOS).body()));
        assertThat(after).hasSize(before.size() + count);
        assertThat(after).containsAll(unique);
        assertThat(after).isSortedAccordingTo((a, b) -> Long.compare(b, a));
    }

    // ---------- 辅助 ----------

    private static final String INVALID_TITLE = "INVALID_TITLE";
    private static final String INVALID_JSON = "INVALID_JSON";
    private static final String NOT_FOUND = "NOT_FOUND";

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private HttpResponse<String> get(String path) throws Exception {
        // MockitoBean  resets mock state after each HTTP request; re-register before GET.
        org.mockito.Mockito.when(todoMapper.selectList(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(invocation -> snapshot());
        HttpRequest request = HttpRequest.newBuilder(URI.create(url(path))).GET().build();
        return http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> postTitle(String title) throws Exception {
        return postTitle(title, null);
    }

    private HttpResponse<String> postTitle(String title, String body) throws Exception {
        String json = body == null
                ? mapper.writeValueAsString(Map.of("title", title))
                : "{\"title\":" + mapper.writeValueAsString(title) + ",\"body\":"
                        + mapper.writeValueAsString(body) + "}";
        return post(JSON, json);
    }

    private HttpResponse<String> post(String contentType, String body) throws Exception {
        return post(contentType, body, TODOS);
    }

    private HttpResponse<String> post(String contentType, String body, String path) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url(path)));
        if (contentType != null) {
            builder.header("Content-Type", contentType);
        }
        // 请求体的 JSON 与 Content-Type 解析仍由 controller 执行；存储替身已在 @BeforeEach 配好。
        HttpRequest request = builder
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.getBytes(StandardCharsets.UTF_8)))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> patch(String path, String body) throws Exception {
        // 重新注册 update 桩：Spring 的 MockitoBean 会在每次请求后重置 mock，
        // 否则 update(null, wrapper) 返回 0，PATCH 会误答 500。
        registerUpdateStub();
        org.mockito.Mockito.when(todoMapper.insert(org.mockito.ArgumentMatchers.any(Todo.class)))
                .thenAnswer(invocation -> insert(invocation.getArgument(0, Todo.class)));
        org.mockito.Mockito.when(todoMapper.selectById(org.mockito.ArgumentMatchers.anyLong()))
                .thenAnswer(invocation -> selectById(invocation.getArgument(0, Long.class)));
        org.mockito.Mockito.when(todoMapper.selectList(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(invocation -> snapshot());
        HttpRequest request = HttpRequest.newBuilder(URI.create(url(path)))
                .header("Content-Type", JSON)
                .method("PATCH", HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> delete(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url(path))).DELETE().build();
        return http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private interface Request {
        HttpResponse<String> send() throws Exception;
    }

    /** 断言请求以 400 和指定的错误码被拒绝，并且列表没有因此多出条目。 */
    private void assertRejectedWithoutAdding(String expectedCode, Request request) throws Exception {
        List<Long> before = ids(mapper.readTree(get(TODOS).body()));

        HttpResponse<String> response = request.send();

        assertThat(response.statusCode()).isEqualTo(400);
        assertError(response, expectedCode);
        assertThat(ids(mapper.readTree(get(TODOS).body()))).isEqualTo(before);
    }

    private void assertNotFound(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(404);
        assertError(response, NOT_FOUND);
    }

    private void assertError(HttpResponse<String> response, String expectedCode) {
        assertJsonContentType(response);
        JsonNode json = mapper.readTree(response.body());
        assertThat(json.size()).isEqualTo(1);
        JsonNode error = json.get("error");
        assertThat(error).isNotNull();
        assertThat(error.size()).isEqualTo(2);
        assertThat(error.get("code").asString()).isEqualTo(expectedCode);
        assertThat(error.get("message").asString()).isNotBlank();
    }

    private void assertJsonContentType(HttpResponse<String> response) {
        assertThat(response.headers().firstValue("Content-Type").orElse(""))
                .isEqualTo(ApiJson.CONTENT_TYPE);
    }

    private void assertTodoShape(JsonNode todo) {
        assertThat(todo.isObject()).isTrue();
        assertThat(todo.size()).isEqualTo(5);
        assertThat(todo.has("id")).isTrue();
        assertThat(todo.has("title")).isTrue();
        assertThat(todo.has("body")).isTrue();
        assertThat(todo.has("completed")).isTrue();
        assertThat(todo.get("completed").isBoolean()).isTrue();
        assertThat(todo.has("createdAt")).isTrue();
        assertThat(todo.get("createdAt").asString()).matches(CREATED_AT);
    }

    private static List<Long> ids(JsonNode list) {
        List<Long> ids = new ArrayList<>();
        for (JsonNode todo : list) {
            ids.add(todo.get("id").longValue());
        }
        return ids;
    }
}
