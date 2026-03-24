package cn.dbmcp.core.service;

import cn.dbmcp.core.model.MaskTemplate;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MaskTemplateEngine {
    private static final Pattern EMAIL_FRAGMENT_PATTERN = Pattern.compile(
            "[A-Za-z0-9](?:[A-Za-z0-9._%+\\-]*[A-Za-z0-9])?@[A-Za-z0-9](?:[A-Za-z0-9\\-]*[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9\\-]*[A-Za-z0-9])?)+"
    );

    public Object apply(MaskTemplate template, Object rawValue) {
        if (rawValue == null) {
            return null;
        }
        if (template == null) {
            return "******";
        }
        String value = rawValue.toString();
        return switch (template) {
            case PHONE_CN -> maskKeepingEdges(value, 3, 4);
            case EMAIL_BASIC -> maskEmail(value);
            case ID_CARD_CN -> maskKeepingEdges(value, 6, 4);
            case QQ_BASIC, WECHAT_BASIC -> maskKeepingEdges(value, 2, 2);
            case ADDRESS_BASIC -> maskKeepingEdges(value, 6, 0);
            case NAME_EDGE -> maskName(value);
            case ACCOUNT_EDGE -> maskAccountId(value);
        };
    }

    private String maskEmail(String value) {
        Matcher matcher = EMAIL_FRAGMENT_PATTERN.matcher(value);
        StringBuilder builder = new StringBuilder();
        int lastIndex = 0;
        boolean replaced = false;
        while (matcher.find()) {
            builder.append(value, lastIndex, matcher.start());
            builder.append(maskSingleEmail(matcher.group()));
            lastIndex = matcher.end();
            replaced = true;
        }
        if (!replaced) {
            return maskKeepingEdges(value, 2, 1);
        }
        builder.append(value, lastIndex, value.length());
        return builder.toString();
    }

    private String maskSingleEmail(String value) {
        int atIndex = value.indexOf('@');
        if (atIndex <= 0 || atIndex == value.length() - 1) {
            return maskKeepingEdges(value, 2, 1);
        }
        String localPart = value.substring(0, atIndex);
        String domainPart = value.substring(atIndex + 1);
        return maskEmailLocalPart(localPart) + "@" + maskEmailDomain(domainPart);
    }

    private String maskEmailLocalPart(String localPart) {
        int plusIndex = localPart.indexOf('+');
        if (plusIndex > 0 && plusIndex < localPart.length() - 1) {
            return maskEmailLocalToken(localPart.substring(0, plusIndex), false)
                    + "+"
                    + maskEmailLocalToken(localPart.substring(plusIndex + 1), true);
        }
        return maskEmailLocalToken(localPart, false);
    }

    private String maskEmailLocalToken(String token, boolean maskAll) {
        int alphaNumericCount = countAsciiAlphaNumeric(token);
        if (alphaNumericCount == 0) {
            return token;
        }
        if (maskAll) {
            return maskAsciiAlphaNumeric(token, 0, 0);
        }

        int visiblePrefixCount;
        int visibleSuffixCount;
        if (alphaNumericCount == 1) {
            visiblePrefixCount = 0;
            visibleSuffixCount = 0;
        } else if (alphaNumericCount == 2) {
            visiblePrefixCount = 1;
            visibleSuffixCount = 0;
        } else if (alphaNumericCount <= 4) {
            visiblePrefixCount = 1;
            visibleSuffixCount = 1;
        } else if (alphaNumericCount <= 8) {
            visiblePrefixCount = 2;
            visibleSuffixCount = 1;
        } else {
            visiblePrefixCount = 2;
            visibleSuffixCount = 2;
        }
        return maskAsciiAlphaNumeric(token, visiblePrefixCount, visibleSuffixCount);
    }

    private String maskEmailDomain(String domain) {
        String[] labels = domain.split("\\.");
        if (labels.length < 2) {
            return "***";
        }

        int suffixLabelCount = emailDomainSuffixLabelCount(labels);
        int prefixLabelCount = labels.length - suffixLabelCount;
        if (prefixLabelCount <= 0) {
            suffixLabelCount = 1;
            prefixLabelCount = labels.length - suffixLabelCount;
        }

        String maskedPrefix = maskEmailDomainPrefix(labels, prefixLabelCount);
        String suffix = joinLabels(labels, prefixLabelCount, labels.length);
        if (maskedPrefix.isEmpty()) {
            return suffix;
        }
        return maskedPrefix + "." + suffix;
    }

    private int emailDomainSuffixLabelCount(String[] labels) {
        if (labels.length >= 2) {
            String topLevel = labels[labels.length - 1];
            String secondLevel = labels[labels.length - 2];
            if (topLevel.length() == 2 && secondLevel.length() <= 3) {
                return 2;
            }
        }
        return 1;
    }

    private String maskEmailDomainPrefix(String[] labels, int prefixLabelCount) {
        StringBuilder builder = new StringBuilder();
        boolean keptFirstVisible = false;
        int maskedAlphaNumericCount = 0;
        for (int index = 0; index < prefixLabelCount; index++) {
            if (index > 0) {
                builder.append('.');
            }
            String label = labels[index];
            for (int charIndex = 0; charIndex < label.length(); charIndex++) {
                char current = label.charAt(charIndex);
                if (isAsciiAlphaNumeric(current)) {
                    if (!keptFirstVisible) {
                        builder.append(current);
                        keptFirstVisible = true;
                    } else {
                        builder.append('*');
                        maskedAlphaNumericCount++;
                    }
                } else {
                    builder.append(current);
                }
            }
        }
        if (keptFirstVisible && maskedAlphaNumericCount == 0) {
            builder.append('*');
        }
        return builder.toString();
    }

    private String joinLabels(String[] labels, int startInclusive, int endExclusive) {
        StringBuilder builder = new StringBuilder();
        for (int index = startInclusive; index < endExclusive; index++) {
            if (builder.length() > 0) {
                builder.append('.');
            }
            builder.append(labels[index]);
        }
        return builder.toString();
    }

    private String maskAsciiAlphaNumeric(String value, int visiblePrefixCount, int visibleSuffixCount) {
        int alphaNumericCount = countAsciiAlphaNumeric(value);
        if (alphaNumericCount == 0) {
            return value;
        }
        int suffixStart = Math.max(visiblePrefixCount, alphaNumericCount - visibleSuffixCount);
        StringBuilder builder = new StringBuilder(value.length());
        int seenAlphaNumeric = 0;
        for (int index = 0; index < value.length(); index++) {
            char current = value.charAt(index);
            if (isAsciiAlphaNumeric(current)) {
                boolean keepVisible = seenAlphaNumeric < visiblePrefixCount || seenAlphaNumeric >= suffixStart;
                builder.append(keepVisible ? current : '*');
                seenAlphaNumeric++;
            } else {
                builder.append(current);
            }
        }
        return builder.toString();
    }

    private int countAsciiAlphaNumeric(String value) {
        int count = 0;
        for (int index = 0; index < value.length(); index++) {
            if (isAsciiAlphaNumeric(value.charAt(index))) {
                count++;
            }
        }
        return count;
    }

    private boolean isAsciiAlphaNumeric(char value) {
        return (value >= '0' && value <= '9')
                || (value >= 'A' && value <= 'Z')
                || (value >= 'a' && value <= 'z');
    }

    private String maskKeepingEdges(String value, int prefixLength, int suffixLength) {
        if (value.isEmpty()) {
            return value;
        }
        if (value.length() >= prefixLength + suffixLength + 1) {
            return value.substring(0, prefixLength)
                    + "*".repeat(value.length() - prefixLength - suffixLength)
                    + value.substring(value.length() - suffixLength);
        }
        if (value.length() >= 3) {
            return value.substring(0, 1) + "*".repeat(value.length() - 2) + value.substring(value.length() - 1);
        }
        return "*".repeat(value.length());
    }

    private String maskName(String value) {
        if (value.isEmpty()) {
            return value;
        }
        if (isShortChineseName(value)) {
            return switch (value.length()) {
                case 2 -> value.substring(0, 1) + "*";
                case 3 -> value.substring(0, 1) + "*" + value.substring(2);
                case 4 -> value.substring(0, 1) + "**" + value.substring(3);
                default -> value;
            };
        }
        return switch (value.length()) {
            case 1 -> "*";
            case 2 -> value.substring(0, 1) + "*";
            case 3 -> value.substring(0, 1) + "*" + value.substring(2);
            default -> {
                if (value.length() <= 6) {
                    yield maskKeepingEdges(value, 1, 1);
                }
                if (value.length() <= 12) {
                    yield maskKeepingEdges(value, 2, 4);
                }
                yield maskKeepingEdges(value, 3, 3);
            }
        };
    }

    private String maskAccountId(String value) {
        if (value.isEmpty()) {
            return value;
        }
        return switch (value.length()) {
            case 1 -> "*";
            case 2 -> value.substring(0, 1) + "*";
            default -> {
                if (value.length() <= 4) {
                    yield maskKeepingEdges(value, 1, 1);
                }
                if (value.length() <= 8) {
                    yield maskKeepingEdges(value, 2, 2);
                }
                if (value.length() <= 14) {
                    yield maskKeepingEdges(value, 3, 2);
                }
                yield maskKeepingEdges(value, 3, 3);
            }
        };
    }

    private boolean isShortChineseName(String value) {
        if (value.length() < 2 || value.length() > 4) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            if (Character.UnicodeScript.of(value.charAt(i)) != Character.UnicodeScript.HAN) {
                return false;
            }
        }
        return true;
    }
}
