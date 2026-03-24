package cn.dbmcp.core.adapter;

import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MongoDbAdapterTest {
    @Test
    void buildConnectionStringIncludesAuthDatabaseAndOptions() throws Exception {
        MongoDbAdapter adapter = new MongoDbAdapter();
        ConnectionDraft draft = new ConnectionDraft(
                null,
                "mongo",
                DbType.MONGODB,
                "127.0.0.1",
                27017,
                "appdb",
                null,
                "dbmcp",
                "dbmcp123",
                "authSource=admin;retryWrites=false",
                true
        );

        String connectionString = (String) invoke(adapter, "buildConnectionString",
                new Class<?>[]{ConnectionDraft.class},
                draft);

        assertTrue(connectionString.startsWith("mongodb://dbmcp:dbmcp123@127.0.0.1:27017/appdb?"));
        assertTrue(connectionString.contains("authSource=admin"));
        assertTrue(connectionString.contains("retryWrites=false"));
        assertTrue(connectionString.contains("serverSelectionTimeoutMS=10000"));
    }

    @Test
    void flattenIntoTurnsNestedDocumentsIntoDotPathsAndJsonStrings() throws Exception {
        MongoDbAdapter adapter = new MongoDbAdapter();
        Map<String, Object> row = new LinkedHashMap<>();
        Document document = new Document("_id", new ObjectId("507f1f77bcf86cd799439011"))
                .append("customer_name", "Alice Zhang")
                .append("contact", new Document("phone", "13800008000").append("address", "Shanghai"))
                .append("tags", List.of("sample", "preview"))
                .append("created_at", Date.from(Instant.parse("2026-03-21T09:00:00Z")));

        invoke(adapter, "flattenInto", new Class<?>[]{Map.class, String.class, Object.class}, row, null, document);

        assertEquals("507f1f77bcf86cd799439011", row.get("_id"));
        assertEquals("Alice Zhang", row.get("customer_name"));
        assertEquals("13800008000", row.get("contact.phone"));
        assertEquals("Shanghai", row.get("contact.address"));
        assertEquals("[\"sample\",\"preview\"]", row.get("tags"));
        assertTrue(String.valueOf(row.get("created_at")).startsWith("2026-03-21T09:00:00"));
    }

    private Object invoke(Object target, String methodName, Class<?>[] parameterTypes, Object... args) throws Exception {
        Method method = target.getClass().getDeclaredMethod(methodName, parameterTypes);
        method.setAccessible(true);
        return method.invoke(target, args);
    }
}
