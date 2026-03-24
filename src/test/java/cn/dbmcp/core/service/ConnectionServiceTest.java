package cn.dbmcp.core.service;

import cn.dbmcp.core.adapter.DatabaseAdapterFactory;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;
import cn.dbmcp.core.store.ProfileRepository;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ConnectionServiceTest {
    private final ConnectionService service = new ConnectionService(new DatabaseAdapterFactory(), noopRepository());

    @Test
    void validateConnectionDraftAllowsMongoDbAndRedisWithoutUsername() {
        assertDoesNotThrow(() -> service.validateConnectionDraft(new ConnectionDraft(
                null,
                "mongo",
                DbType.MONGODB,
                "127.0.0.1",
                27017,
                "appdb",
                null,
                "",
                "",
                null,
                true
        )));

        assertDoesNotThrow(() -> service.validateConnectionDraft(new ConnectionDraft(
                null,
                "redis",
                DbType.REDIS,
                "127.0.0.1",
                6379,
                "0",
                null,
                "",
                "",
                null,
                true
        )));
    }

    @Test
    void validateConnectionDraftRejectsNonNumericRedisLogicalDb() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () ->
                service.validateConnectionDraft(new ConnectionDraft(
                        null,
                        "redis",
                        DbType.REDIS,
                        "127.0.0.1",
                        6379,
                        "db0",
                        null,
                        "",
                        "",
                        null,
                        true
                )));
        assertEquals(true, error.getMessage().contains("Redis"));
    }

    @Test
    void defaultSchemaNameTracksMongoDatabaseAndRedisLogicalDb() {
        assertEquals("appdb", service.defaultSchemaName(new ConnectionDraft(
                null,
                "mongo",
                DbType.MONGODB,
                "127.0.0.1",
                27017,
                "appdb",
                null,
                "",
                "",
                null,
                true
        )));

        assertEquals("db2", service.defaultSchemaName(new ConnectionDraft(
                null,
                "redis",
                DbType.REDIS,
                "127.0.0.1",
                6379,
                "2",
                null,
                "",
                "",
                null,
                true
        )));
    }

    private ProfileRepository noopRepository() {
        return (ProfileRepository) Proxy.newProxyInstance(
                ConnectionServiceTest.class.getClassLoader(),
                new Class<?>[]{ProfileRepository.class},
                (proxy, method, args) -> {
                    if ("findProfiles".equals(method.getName())) {
                        return List.of();
                    }
                    if ("findProfile".equals(method.getName())) {
                        return Optional.empty();
                    }
                    if ("loadAutoSensitiveMaskEnabled".equals(method.getName())) {
                        return false;
                    }
                    throw new UnsupportedOperationException(method.getName());
                }
        );
    }
}
