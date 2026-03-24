package cn.dbmcp.ui;

import cn.dbmcp.core.model.ConnectionProfile;

import java.util.Locale;

record NavigationEntry(NavigationKind kind,
                       Long profileId,
                       String label,
                       String catalogName,
                       String schemaName,
                       String objectType,
                       String objectName,
                       String remarks) {
    static NavigationEntry root() {
        return new NavigationEntry(NavigationKind.ROOT, null, "ROOT", null, null, null, null, null);
    }

    static NavigationEntry placeholder() {
        return placeholder("LOADING");
    }

    static NavigationEntry placeholder(String label) {
        return new NavigationEntry(NavigationKind.PLACEHOLDER, null, label, null, null, null, null, null);
    }

    static NavigationEntry connection(ConnectionProfile profile) {
        return new NavigationEntry(NavigationKind.CONNECTION, profile.id(), profile.name(), null, null, null, null, null);
    }

    static NavigationEntry catalog(long profileId, String catalogName) {
        return new NavigationEntry(NavigationKind.CATALOG, profileId, catalogName, catalogName, null, null, null, null);
    }

    static NavigationEntry schema(long profileId, String schemaName) {
        return schema(profileId, null, schemaName);
    }

    static NavigationEntry schema(long profileId, String catalogName, String schemaName) {
        return new NavigationEntry(NavigationKind.SCHEMA, profileId, schemaName, catalogName, schemaName, null, null, null);
    }

    static NavigationEntry category(long profileId, String schemaName, String objectType, String label) {
        return category(profileId, null, schemaName, objectType, label);
    }

    static NavigationEntry category(long profileId, String catalogName, String schemaName, String objectType, String label) {
        return new NavigationEntry(NavigationKind.CATEGORY, profileId, label, catalogName, schemaName, objectType, null, null);
    }

    static NavigationEntry object(long profileId, String schemaName, String objectType, String objectName, String remarks) {
        return object(profileId, null, schemaName, objectType, objectName, remarks);
    }

    static NavigationEntry object(long profileId, String catalogName, String schemaName, String objectType, String objectName, String remarks) {
        return new NavigationEntry(NavigationKind.OBJECT, profileId, objectName, catalogName, schemaName, objectType, objectName, remarks);
    }

    String displayText() {
        return label;
    }

    String cellId() {
        return switch (kind) {
            case CONNECTION -> "nav-node-connection-" + sanitize(label);
            case CATALOG -> "nav-node-catalog-" + sanitize(catalogName);
            case SCHEMA -> "nav-node-schema-" + sanitize(catalogName) + "-" + sanitize(schemaName);
            case CATEGORY -> "nav-node-category-" + sanitize(catalogName) + "-" + sanitize(schemaName) + "-" + sanitize(objectType);
            case OBJECT -> "nav-node-object-" + sanitize(catalogName) + "-" + sanitize(schemaName) + "-" + sanitize(objectType) + "-" + sanitize(objectName);
            default -> null;
        };
    }

    static String sanitize(String value) {
        if (value == null || value.isBlank()) {
            return "empty";
        }
        StringBuilder builder = new StringBuilder();
        char previous = 0;
        for (char current : value.toLowerCase(Locale.ROOT).toCharArray()) {
            char normalized = Character.isLetterOrDigit(current) ? current : '-';
            if (normalized == '-' && previous == '-') {
                continue;
            }
            builder.append(normalized);
            previous = normalized;
        }
        String sanitized = builder.toString();
        while (sanitized.startsWith("-")) {
            sanitized = sanitized.substring(1);
        }
        while (sanitized.endsWith("-")) {
            sanitized = sanitized.substring(0, sanitized.length() - 1);
        }
        return sanitized.isBlank() ? "empty" : sanitized;
    }
}

enum NavigationKind {
    ROOT,
    CONNECTION,
    CATALOG,
    SCHEMA,
    CATEGORY,
    OBJECT,
    PLACEHOLDER
}
