package fr.mehdi.chessalizer.android;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Android compile les regex avec ICU, plus strict que le JDK : un « } » ou un « ] » nu hors classe
 * de caractères y lève PatternSyntaxException (dans un initialiseur statique → ExceptionInInitializerError
 * au démarrage de l'appli, alors que tous les tests JVM passent). On vérifie les regex du code partagé.
 */
public class AndroidRegexTest {

    private static final Pattern LITERAL = Pattern.compile(
            "(?:Pattern\\.compile|\\.matches|\\.split|\\.replaceAll|\\.replaceFirst)\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    /** Problème ICU de la regex (sur le texte déjà déséchappé), ou null si elle est portable. */
    static String problem(String regex) {
        boolean inClass = false;
        for (int i = 0; i < regex.length(); i++) {
            char c = regex.charAt(i);
            if (c == '\\') {
                i++;                                            // caractère échappé
            } else if (inClass) {
                if (c == ']' && regex.charAt(i - 1) != '[' && !regex.startsWith("[^]", i - 2)) inClass = false;
            } else if (c == '[') {
                inClass = true;
            } else if (c == ']') {
                return "« ] » nu à l'index " + i;
            } else if (c == '{') {
                int end = regex.indexOf('}', i);
                if (end < 0 || !regex.substring(i + 1, end).matches("\\d+(,\\d*)?")) {
                    return "« { » nu à l'index " + i;
                }
                i = end;                                        // quantificateur {n,m}
            } else if (c == '}') {
                return "« } » nu à l'index " + i;
            }
        }
        return null;
    }

    static String unescapeJava(String s) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 == s.length()) {
                out.append(c);
                continue;
            }
            char n = s.charAt(++i);
            out.append(n == 'n' ? '\n' : n == 't' ? '\t' : n == 'r' ? '\r' : n);
        }
        return out.toString();
    }

    @Test
    public void detectorCatchesWhatIcuRejects() {
        assertTrue(problem("\\{[^}]*}") != null);
        assertTrue(problem("^\\[a\"]$") != null);
        assertEquals(null, problem("\\{[^\\}]*\\}"));
        assertEquals(null, problem("[a-z0-9_-]{3,25}"));
        assertEquals(null, problem("(?m)^\\s*\\[[^\\]]*\\]\\s*$"));
    }

    @Test
    public void sharedCodeRegexesArePortableToAndroid() throws IOException {
        Path root = Paths.get("build/generated/shared/java");
        assertTrue("sources partagées absentes : " + root.toAbsolutePath(), Files.isDirectory(root));
        List<String> problems = new ArrayList<>();
        int checked = 0;
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".java"))::iterator) {
                Matcher m = LITERAL.matcher(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
                while (m.find()) {
                    checked++;
                    String regex = unescapeJava(m.group(1));
                    String problem = problem(regex);
                    if (problem != null) problems.add(file.getFileName() + " : " + regex + " → " + problem);
                }
            }
        }
        assertTrue("aucune regex trouvée", checked > 10);
        assertTrue(String.join("\n", problems), problems.isEmpty());
    }
}
