package ru.layren.reviews.adapter.inbound;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class JsonCodec {
    private JsonCodec() { }

    public static Map<String, Object> parseObject(String json) {
        Parser parser = new Parser(json);
        Object value = parser.parseValue(0);
        parser.skipWhitespace();
        if (!parser.isAtEnd() || !(value instanceof Map)) {
            throw new IllegalArgumentException("Expected a JSON object");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> object = (Map<String, Object>) value;
        return object;
    }

    public static String write(Object value) {
        StringBuilder result = new StringBuilder();
        writeValue(value, result);
        return result.toString();
    }

    private static void writeValue(Object value, StringBuilder result) {
        if (value == null) {
            result.append("null");
        } else if (value instanceof String) {
            writeString((String) value, result);
        } else if (value instanceof Number || value instanceof Boolean) {
            result.append(value.toString());
        } else if (value instanceof Map) {
            result.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                if (!first) result.append(',');
                first = false;
                writeString(String.valueOf(entry.getKey()), result);
                result.append(':');
                writeValue(entry.getValue(), result);
            }
            result.append('}');
        } else if (value instanceof Iterable) {
            result.append('[');
            boolean first = true;
            for (Object item : (Iterable<?>) value) {
                if (!first) result.append(',');
                first = false;
                writeValue(item, result);
            }
            result.append(']');
        } else {
            throw new IllegalArgumentException("Unsupported JSON value type");
        }
    }

    private static void writeString(String value, StringBuilder result) {
        result.append('"');
        for (int index = 0; index < value.length(); index++) {
            char current = value.charAt(index);
            switch (current) {
                case '"': result.append("\\\""); break;
                case '\\': result.append("\\\\"); break;
                case '\b': result.append("\\b"); break;
                case '\f': result.append("\\f"); break;
                case '\n': result.append("\\n"); break;
                case '\r': result.append("\\r"); break;
                case '\t': result.append("\\t"); break;
                default:
                    if (current < 0x20) {
                        result.append(String.format("\\u%04x", Integer.valueOf(current)));
                    } else {
                        result.append(current);
                    }
            }
        }
        result.append('"');
    }

    private static final class Parser {
        private final String source;
        private int position;

        private Parser(String source) {
            this.source = source;
        }

        private Object parseValue(int depth) {
            if (depth > 32) throw error();
            skipWhitespace();
            if (isAtEnd()) throw error();
            char current = source.charAt(position);
            if (current == '{') return parseObject(depth + 1);
            if (current == '[') return parseArray(depth + 1);
            if (current == '"') return parseString();
            if (current == 't') return parseLiteral("true", Boolean.TRUE);
            if (current == 'f') return parseLiteral("false", Boolean.FALSE);
            if (current == 'n') return parseLiteral("null", null);
            if (current == '-' || isDigit(current)) return parseNumber();
            throw error();
        }

        private Map<String, Object> parseObject(int depth) {
            position++;
            skipWhitespace();
            Map<String, Object> result = new LinkedHashMap<String, Object>();
            if (take('}')) return result;
            while (true) {
                skipWhitespace();
                if (isAtEnd() || source.charAt(position) != '"') throw error();
                String key = parseString();
                skipWhitespace();
                if (!take(':')) throw error();
                Object value = parseValue(depth);
                if (result.containsKey(key)) throw error();
                result.put(key, value);
                skipWhitespace();
                if (take('}')) return result;
                if (!take(',')) throw error();
            }
        }

        private List<Object> parseArray(int depth) {
            position++;
            skipWhitespace();
            List<Object> result = new ArrayList<Object>();
            if (take(']')) return result;
            while (true) {
                result.add(parseValue(depth));
                skipWhitespace();
                if (take(']')) return result;
                if (!take(',')) throw error();
            }
        }

        private String parseString() {
            if (!take('"')) throw error();
            StringBuilder result = new StringBuilder();
            while (!isAtEnd()) {
                char current = source.charAt(position++);
                if (current == '"') return result.toString();
                if (current < 0x20) throw error();
                if (current != '\\') {
                    result.append(current);
                    continue;
                }
                if (isAtEnd()) throw error();
                char escaped = source.charAt(position++);
                switch (escaped) {
                    case '"': result.append('"'); break;
                    case '\\': result.append('\\'); break;
                    case '/': result.append('/'); break;
                    case 'b': result.append('\b'); break;
                    case 'f': result.append('\f'); break;
                    case 'n': result.append('\n'); break;
                    case 'r': result.append('\r'); break;
                    case 't': result.append('\t'); break;
                    case 'u': result.append(parseUnicodeEscape()); break;
                    default: throw error();
                }
            }
            throw error();
        }

        private char parseUnicodeEscape() {
            if (position + 4 > source.length()) throw error();
            try {
                char value = (char) Integer.parseInt(source.substring(position, position + 4), 16);
                position += 4;
                return value;
            } catch (NumberFormatException exception) {
                throw error();
            }
        }

        private BigDecimal parseNumber() {
            int start = position;
            take('-');
            if (take('0')) {
                if (!isAtEnd() && isDigit(source.charAt(position))) throw error();
            } else {
                if (isAtEnd() || !isDigitOneToNine(source.charAt(position))) throw error();
                while (!isAtEnd() && isDigit(source.charAt(position))) position++;
            }
            if (take('.')) {
                if (isAtEnd() || !isDigit(source.charAt(position))) throw error();
                while (!isAtEnd() && isDigit(source.charAt(position))) position++;
            }
            if (!isAtEnd() && (source.charAt(position) == 'e' || source.charAt(position) == 'E')) {
                position++;
                if (!isAtEnd() && (source.charAt(position) == '+' || source.charAt(position) == '-')) position++;
                if (isAtEnd() || !isDigit(source.charAt(position))) throw error();
                while (!isAtEnd() && isDigit(source.charAt(position))) position++;
            }
            try {
                return new BigDecimal(source.substring(start, position));
            } catch (NumberFormatException exception) {
                throw error();
            }
        }

        private Object parseLiteral(String literal, Object value) {
            if (!source.startsWith(literal, position)) throw error();
            position += literal.length();
            return value;
        }

        private void skipWhitespace() {
            while (!isAtEnd()) {
                char current = source.charAt(position);
                if (current == ' ' || current == '\t' || current == '\r' || current == '\n') {
                    position++;
                } else {
                    break;
                }
            }
        }

        private boolean take(char expected) {
            if (!isAtEnd() && source.charAt(position) == expected) {
                position++;
                return true;
            }
            return false;
        }

        private boolean isAtEnd() {
            return position >= source.length();
        }

        private IllegalArgumentException error() {
            return new IllegalArgumentException("Malformed JSON");
        }

        private static boolean isDigit(char value) { return value >= '0' && value <= '9'; }
        private static boolean isDigitOneToNine(char value) { return value >= '1' && value <= '9'; }
    }
}
