package com.careloop.patient.core.pack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Evaluates a pack's safety-rule expressions on the phone, with no network.
 *
 * Grammar (whitespace between tokens is free):
 * <pre>
 *   expr       := or
 *   or         := and ( ("or" | "||") and )*
 *   and        := unary ( ("and" | "&&") unary )*
 *   unary      := ("not" | "!") unary | "(" expr ")" | comparison
 *   comparison := operand ( (">" | ">=" | "<" | "<=" | "==" | "!=" | "contains") operand )?
 *   operand    := number | 'text' | "text" | name     (name: letters, digits, "_" and ".")
 * </pre>
 * Names are looked up in the facts map: readings such as glucose_mg_dl or systolic_mmhg (numbers),
 * and answers as answers.&lt;question id&gt; (a string, a number, or a list of strings for multi questions).
 * A comparison with a missing fact is unknown, and unknown stays unknown through "not", "and", and "or"
 * (three-valued logic), so a rule never fires because of data the phone does not have.
 * An expression that does not parse never fires.
 */
public final class SafetyRuleEvaluator {
    private SafetyRuleEvaluator() {}

    /** Rules that match the facts, most urgent first. */
    public static List<SafetyRule> matching(Collection<SafetyRule> rules, Map<String, Object> facts) {
        List<SafetyRule> out = new ArrayList<>();
        for (SafetyRule r : rules) if (matches(r.when, facts)) out.add(r);
        out.sort(Comparator.comparingInt(SafetyRule::urgency).reversed());
        return out;
    }

    public static boolean matches(String expression, Map<String, Object> facts) {
        try {
            Parser p = new Parser(tokenize(expression), facts);
            Object v = p.expr();
            if (!p.atEnd()) return false;
            return Boolean.TRUE.equals(v);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** The fact names an expression reads, such as glucose_mg_dl or answers.headache. Empty when it does not parse. */
    public static Set<String> names(String expression) {
        Set<String> out = new HashSet<>();
        if (!isValid(expression)) return out;
        for (Token t : tokenize(expression)) if (t.kind == 'i') out.add(t.text);
        return out;
    }

    /** True when the expression parses. Used to report bad rules in a pack. */
    public static boolean isValid(String expression) {
        try {
            Parser p = new Parser(tokenize(expression), java.util.Collections.<String, Object>emptyMap());
            p.expr();
            return p.atEnd();
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static final Object MISSING = new Object();

    private static final class Token {
        final char kind;   // n = number, s = string, i = name, o = operator, ( or )
        final String text;
        Token(char kind, String text) { this.kind = kind; this.text = text; }
    }

    static List<Token> tokenize(String s) {
        if (s == null) throw new IllegalArgumentException("empty");
        List<Token> out = new ArrayList<>();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) { i++; continue; }
            if (c == '(' || c == ')') { out.add(new Token(c, String.valueOf(c))); i++; continue; }
            if (c == '\'' || c == '"') {
                int j = s.indexOf(c, i + 1);
                if (j < 0) throw new IllegalArgumentException("unclosed string");
                out.add(new Token('s', s.substring(i + 1, j)));
                i = j + 1;
                continue;
            }
            if (Character.isDigit(c) || (c == '-' && i + 1 < s.length() && Character.isDigit(s.charAt(i + 1))
                    && (out.isEmpty() || out.get(out.size() - 1).kind == 'o' || out.get(out.size() - 1).kind == '('))) {
                int j = i + 1;
                while (j < s.length() && (Character.isDigit(s.charAt(j)) || s.charAt(j) == '.')) j++;
                out.add(new Token('n', s.substring(i, j)));
                i = j;
                continue;
            }
            if (Character.isLetter(c) || c == '_') {
                int j = i + 1;
                while (j < s.length() && (Character.isLetterOrDigit(s.charAt(j)) || s.charAt(j) == '_' || s.charAt(j) == '.')) j++;
                String w = s.substring(i, j);
                String lw = w.toLowerCase(Locale.ROOT);
                if (lw.equals("and") || lw.equals("or") || lw.equals("not") || lw.equals("contains")) {
                    out.add(new Token('o', lw));
                } else if (lw.equals("true") || lw.equals("false")) {
                    out.add(new Token('b', lw));
                } else {
                    out.add(new Token('i', w));
                }
                i = j;
                continue;
            }
            String two = i + 1 < s.length() ? s.substring(i, i + 2) : "";
            if (two.equals(">=") || two.equals("<=") || two.equals("==") || two.equals("!=")
                    || two.equals("&&") || two.equals("||")) {
                out.add(new Token('o', two.equals("&&") ? "and" : two.equals("||") ? "or" : two));
                i += 2;
                continue;
            }
            if (c == '>' || c == '<' || c == '!') {
                out.add(new Token('o', c == '!' ? "not" : String.valueOf(c)));
                i++;
                continue;
            }
            throw new IllegalArgumentException("unexpected character");
        }
        if (out.isEmpty()) throw new IllegalArgumentException("empty");
        return out;
    }

    private static final class Parser {
        private final List<Token> t;
        private final Map<String, Object> facts;
        private int pos;

        Parser(List<Token> t, Map<String, Object> facts) { this.t = t; this.facts = facts; }

        boolean atEnd() { return pos == t.size(); }

        private boolean peekOp(String op) {
            return pos < t.size() && t.get(pos).kind == 'o' && t.get(pos).text.equals(op);
        }

        Object expr() {
            Object left = and();
            while (peekOp("or")) {
                pos++;
                Object right = and();
                if (truthy(left) || truthy(right)) left = Boolean.TRUE;
                else left = (left == MISSING || right == MISSING) ? MISSING : Boolean.FALSE;
            }
            return left;
        }

        private Object and() {
            Object left = unary();
            while (peekOp("and")) {
                pos++;
                Object right = unary();
                if (isFalse(left) || isFalse(right)) left = Boolean.FALSE;
                else left = (left == MISSING || right == MISSING) ? MISSING : Boolean.TRUE;
            }
            return left;
        }

        private Object unary() {
            if (peekOp("not")) {
                pos++;
                Object v = unary();
                return v == MISSING ? MISSING : (Object) !truthy(v);
            }
            if (pos < t.size() && t.get(pos).kind == '(') {
                pos++;
                Object v = expr();
                if (pos >= t.size() || t.get(pos).kind != ')') throw new IllegalArgumentException("missing )");
                pos++;
                return v;
            }
            return comparison();
        }

        private Object comparison() {
            Object left = operand();
            if (pos < t.size() && t.get(pos).kind == 'o') {
                String op = t.get(pos).text;
                if (op.equals("and") || op.equals("or") || op.equals("not")) return left;
                pos++;
                Object right = operand();
                return compare(left, op, right);
            }
            return left;
        }

        private Object operand() {
            if (pos >= t.size()) throw new IllegalArgumentException("missing operand");
            Token k = t.get(pos++);
            switch (k.kind) {
                case 'n': return Double.parseDouble(k.text);
                case 's': return k.text;
                case 'b': return Boolean.valueOf(k.text);
                case 'i': {
                    Object v = facts.get(k.text);
                    if (v == null && k.text.startsWith("answers.")) v = facts.get(k.text.substring(8));
                    if (v == null && !k.text.startsWith("answers.")) v = facts.get("answers." + k.text);
                    return v == null ? MISSING : v;
                }
                default: throw new IllegalArgumentException("unexpected token");
            }
        }

        private static boolean truthy(Object v) { return Boolean.TRUE.equals(v); }

        private static boolean isFalse(Object v) { return v != MISSING && !truthy(v); }

        private static Object compare(Object a, String op, Object b) {
            if (a == MISSING || b == MISSING) return MISSING;
            if (op.equals("contains")) {
                if (a instanceof Collection) {
                    for (Object x : (Collection<?>) a) if (equalsLoose(x, b)) return Boolean.TRUE;
                    return Boolean.FALSE;
                }
                if (a instanceof String && b instanceof String) {
                    return ((String) a).toLowerCase(Locale.ROOT).contains(((String) b).toLowerCase(Locale.ROOT));
                }
                return Boolean.FALSE;
            }
            if (op.equals("==")) return equalsLoose(a, b);
            if (op.equals("!=")) return !equalsLoose(a, b);
            if (!(a instanceof Number) || !(b instanceof Number)) return Boolean.FALSE;
            double x = ((Number) a).doubleValue();
            double y = ((Number) b).doubleValue();
            switch (op) {
                case ">": return x > y;
                case ">=": return x >= y;
                case "<": return x < y;
                case "<=": return x <= y;
                default: throw new IllegalArgumentException("unknown operator");
            }
        }

        private static boolean equalsLoose(Object a, Object b) {
            if (a instanceof Number && b instanceof Number) {
                return Math.abs(((Number) a).doubleValue() - ((Number) b).doubleValue()) < 1e-9;
            }
            if (a instanceof String && b instanceof String) return ((String) a).equalsIgnoreCase((String) b);
            return a.equals(b);
        }
    }
}
