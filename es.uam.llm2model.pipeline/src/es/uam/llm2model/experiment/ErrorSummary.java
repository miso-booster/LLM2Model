package es.uam.llm2model.experiment;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One-sentence summary of the exception that made a run fail, joining the messages of the exception
 * and its causes.
 */
public final class ErrorSummary {

    private static final int MAX_LENGTH = 400;

    /** 'org.eclipse.emf.ecore.impl.DynamicEObjectImpl/http:///HTML.ecore#HEAD@2c0d29db{dummy.xmi#head2}' -> HEAD 'head2' */
    private static final Pattern DYNAMIC_OBJECT =
            Pattern.compile("'?[\\w.$]*DynamicEObjectImpl(?:@\\w+)?/[^#\\s]*#(\\w+)@\\w+\\{[^}#]*#?([^}]*)\\}'?");

    /** org.eclipse.emf.ecore.impl.EClassImpl@90c5ddf (name: HTML) (instanceClassName: null) (...) -> HTML */
    private static final Pattern ECLASS = Pattern.compile("'?[\\w.$]*EClassImpl@\\w+ \\(name: (\\w+)\\)(?: \\([^)]*\\))*'?");

    /** Jackson's " at [Source: REDACTED (...); line: 1, column: 1360]" (on its own line) -> " (line 1, column 1360)" */
    private static final Pattern JACKSON_LOCATION =
            Pattern.compile("\\s*at \\[Source: .*?; line: (\\d+), column: (\\d+)\\]", Pattern.DOTALL);

    private ErrorSummary() {
    }

    public static String summarize(Throwable error) {
        List<String> parts = new ArrayList<>();
        for (Throwable t = error; t != null && parts.size() < 8; t = t.getCause() == t ? null : t.getCause()) {
            String message = message(t);
            if (message.isEmpty()) continue;
            if (t.getCause() != null && message.equals(String.valueOf(t.getCause()))) continue; // wraps its cause
            if (parts.stream().anyMatch(p -> p.contains(message))) continue;
            parts.removeIf(message::contains);
            parts.add(message);
        }
        String summary = parts.isEmpty() ? error.getClass().getSimpleName() : String.join(": ", parts);
        summary = shorten(summary);
        return summary.length() <= MAX_LENGTH ? summary : summary.substring(0, MAX_LENGTH - 3) + "...";
    }

    /** The message on one line: its first line plus its first detail line ("- ...") and how many more. */
    private static String message(Throwable t) {
        String message = t.getMessage();
        if (message == null || message.isBlank()) {
            return t.getCause() == null ? t.getClass().getSimpleName() : "";
        }
        message = JACKSON_LOCATION.matcher(message).replaceAll(" (line $1, column $2)");
        List<String> lines = message.lines().map(String::trim).filter(l -> !l.isEmpty()).toList();
        String first = lines.get(0);
        List<String> details = lines.subList(1, lines.size()).stream()
                .map(l -> l.startsWith("- ") ? l.substring(2) : l).toList();
        if (details.isEmpty()) return first;
        String detail = details.get(0) + (details.size() > 1 ? " (and " + (details.size() - 1) + " more)" : "");
        return first.endsWith(":") ? first + " " + detail : first + ": " + detail;
    }

    private static String shorten(String text) {
        text = DYNAMIC_OBJECT.matcher(text).replaceAll(m -> Matcher.quoteReplacement(
                m.group(2).isEmpty() ? m.group(1) : m.group(1) + " '" + m.group(2) + "'"));
        return ECLASS.matcher(text).replaceAll("$1");
    }
}
