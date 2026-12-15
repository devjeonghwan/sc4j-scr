package org.fogofwarlabs.sc4j.scr.core;

import org.fogofwarlabs.sc4j.scr.core.test.TestResourceUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Checks that the main sources of the SC:R modules create threads, timers, executors, parallel streams, default-executor futures and HTTP
 * clients only through the engine's work service ({@code org.fogofwarlabs.sc4j.base.work}).
 */
final class ThreadCreationTest {
    private static final @NotNull String MAIN_SOURCES = "src/main/java";
    private static final @NotNull String JAVA_SUFFIX = ".java";
    /**
     * The sources outside the work service's rule: the standalone recorder tool, and the console's shutdown hook, which is no work.
     */
    private static final @NotNull List<@NotNull String> ALLOWED = List.of(
            "sc-recorder/",
            "scr-client/src/main/java/org/fogofwarlabs/sc4j/scr/client/ConsoleOutputUtils.java"
    );

    private static final @NotNull Pattern THREAD_CREATION = Pattern.compile(
            "new\\s+(java\\.lang\\.)?Thread\\s*\\(" +
            "|\\bextends\\s+(java\\.lang\\.)?Thread\\b(?!\\s*\\.)" +
            "|new\\s+java\\.util\\.Timer\\s*\\(" +
            "|\\bHttpClient\\s*\\.\\s*newHttpClient\\s*\\(" +
            "|\\bThread\\s*\\.\\s*(ofPlatform|ofVirtual|startVirtualThread)\\b" +
            "|\\bExecutors\\s*\\." +
            "|new\\s+(ForkJoinPool|ThreadPoolExecutor|ScheduledThreadPoolExecutor)\\b" +
            "|\\bForkJoinPool\\s*\\.\\s*commonPool\\b" +
            "|\\.\\s*parallelStream\\s*\\(" +
            "|\\.\\s*parallel\\s*\\(\\s*\\)"
    );
    /**
     * A timer of its simple name, checked in the sources that import {@link java.util.Timer} by its name ({@link #TIMER_IMPORT}), or with all of
     * {@code java.util} ({@link #UTIL_IMPORT}) and no other timer ({@link #OTHER_TIMER_IMPORT}).
     */
    private static final @NotNull Pattern TIMER_CREATION = Pattern.compile("new\\s+Timer\\s*\\(");
    private static final @NotNull Pattern TIMER_IMPORT = Pattern.compile("\\bimport\\s+java\\.util\\.Timer\\s*;");
    private static final @NotNull Pattern UTIL_IMPORT = Pattern.compile("\\bimport\\s+java\\.util\\.\\*\\s*;");
    private static final @NotNull Pattern OTHER_TIMER_IMPORT = Pattern.compile("\\bimport\\s+(?!java\\.util\\.Timer\\s*;)[\\w.]+\\.Timer\\s*;");
    /**
     * A future that runs on the common pool when it is given one argument, without an executor.
     */
    private static final @NotNull Pattern ASYNC_FUTURE = Pattern.compile("\\bCompletableFuture\\s*\\.\\s*(supplyAsync|runAsync)\\s*\\(");
    /**
     * A future of {@link #ASYNC_FUTURE} called by its simple name, checked in the sources that import it statically ({@link #ASYNC_IMPORT}).
     */
    private static final @NotNull Pattern IMPORTED_ASYNC_FUTURE = Pattern.compile("(?<![\\w.])(supplyAsync|runAsync)\\s*\\(");
    private static final @NotNull Pattern ASYNC_IMPORT = Pattern.compile(
            "\\bimport\\s+static\\s+java\\.util\\.concurrent\\.CompletableFuture\\.(supplyAsync|runAsync|\\*)\\s*;"
    );
    /**
     * An HTTP client builder, checked for an executor ({@code .executor(...)}) in the rest of its statement.
     */
    private static final @NotNull Pattern HTTP_CLIENT_BUILDER = Pattern.compile("\\bHttpClient\\s*\\.\\s*newBuilder\\s*\\(\\s*\\)");
    private static final @NotNull Pattern EXECUTOR_CALL = Pattern.compile("\\.\\s*executor\\s*\\(");

    /**
     * Removes the comments of a source, keeping string and character literals and line breaks.
     *
     * @param source the source
     * @return the source without comments
     */
    private static @NotNull String removeComments(@NotNull String source) {
        StringBuilder code = new StringBuilder(source.length());
        int index = 0;

        while (index < source.length()) {
            char current = source.charAt(index);
            char next = index + 1 < source.length() ? source.charAt(index + 1) : '\0';

            if (current == '/' && next == '/') {
                while (index < source.length() && source.charAt(index) != '\n') {
                    index++;
                }
            } else if (current == '/' && next == '*') {
                int end = source.indexOf("*/", index + 2);
                int stop = end < 0 ? source.length() : end + 2;

                for (int skipped = index; skipped < stop; skipped++) {
                    if (source.charAt(skipped) == '\n') {
                        code.append('\n');
                    }
                }

                index = stop;
            } else if (current == '"' || current == '\'') {
                int end = index + 1;

                while (end < source.length() && source.charAt(end) != current) {
                    end += source.charAt(end) == '\\' ? 2 : 1;
                }

                code.append(source, index, Math.min(end + 1, source.length()));
                index = end + 1;
            } else {
                code.append(current);
                index++;
            }
        }

        return code.toString();
    }

    /**
     * Returns the index of the closing quote of the string or character literal that starts at an index, or the end of the code.
     *
     * @param code  the code without comments
     * @param index the index of the opening quote
     * @return the index of the closing quote, or the length of the code
     */
    private static int skipLiteral(@NotNull String code, int index) {
        char quote = code.charAt(index);
        int end = index + 1;

        while (end < code.length() && code.charAt(end) != quote) {
            end += code.charAt(end) == '\\' ? 2 : 1;
        }

        return Math.min(end, code.length());
    }

    /**
     * Counts the arguments in the parentheses that open at an index, skipping nested parentheses, brackets, braces and literals.
     *
     * @param code the code without comments
     * @param open the index of the opening parenthesis
     * @return the number of arguments, {@code 0} for none
     */
    private static int countArguments(@NotNull String code, int open) {
        int depth = 0;
        int commas = 0;
        boolean empty = true;

        for (int index = open; index < code.length(); index++) {
            char current = code.charAt(index);

            if (current == '"' || current == '\'') {
                index = skipLiteral(code, index);
                empty = false;
            } else if (current == '(' || current == '[' || current == '{') {
                depth++;
                empty = empty && depth == 1;
            } else if (current == ')' || current == ']' || current == '}') {
                depth--;

                if (depth == 0) {
                    break;
                }
            } else if (depth == 1 && current == ',') {
                commas++;
            } else if (!Character.isWhitespace(current)) {
                empty = false;
            }
        }

        return empty ? 0 : commas + 1;
    }

    /**
     * Returns the index of the semicolon that ends the statement going on at an index, or of the parenthesis, bracket or brace that closes
     * around it, skipping nested ones and literals.
     *
     * @param code the code without comments
     * @param from the index inside the statement
     * @return the index of the end, or the length of the code
     */
    private static int findStatementEnd(@NotNull String code, int from) {
        int depth = 0;

        for (int index = from; index < code.length(); index++) {
            char current = code.charAt(index);

            if (current == '"' || current == '\'') {
                index = skipLiteral(code, index);
            } else if (current == '(' || current == '[' || current == '{') {
                depth++;
            } else if (current == ')' || current == ']' || current == '}') {
                if (depth == 0) {
                    return index;
                }

                depth--;
            } else if (current == ';' && depth == 0) {
                return index;
            }
        }

        return code.length();
    }

    private static void addFinding(@NotNull List<@NotNull String> found, @NotNull String code, int offset, @NotNull String text) {
        int line = 1 + (int) code.substring(0, offset).chars().filter(character -> character == '\n').count();

        found.add(line + ": " + text);
    }

    private static void addFindings(@NotNull List<@NotNull String> found, @NotNull String code, @NotNull Pattern pattern) {
        Matcher matcher = pattern.matcher(code);

        while (matcher.find()) {
            addFinding(found, code, matcher.start(), matcher.group());
        }
    }

    /**
     * Adds the futures a pattern finds that are given fewer than two arguments, without an executor.
     *
     * @param found   the findings, as {@code line: text}
     * @param code    the code without comments
     * @param pattern the pattern of the future calls, ending at their opening parenthesis
     */
    private static void addAsyncFutures(@NotNull List<@NotNull String> found, @NotNull String code, @NotNull Pattern pattern) {
        Matcher matcher = pattern.matcher(code);

        while (matcher.find()) {
            if (countArguments(code, matcher.end() - 1) < 2) {
                addFinding(found, code, matcher.start(), matcher.group());
            }
        }
    }

    /**
     * Finds the threads, timers, executors, parallel streams, futures on the common pool and HTTP clients without an executor that a source
     * creates.
     *
     * @param code the source without comments
     * @return the line and the text of each one found
     */
    private static @NotNull List<@NotNull String> findThreadCreations(@NotNull String code) {
        List<String> found = new ArrayList<>();

        addFindings(found, code, THREAD_CREATION);

        boolean utilTimer = UTIL_IMPORT.matcher(code).find() && !OTHER_TIMER_IMPORT.matcher(code).find();

        if (TIMER_IMPORT.matcher(code).find() || utilTimer) {
            addFindings(found, code, TIMER_CREATION);
        }

        addAsyncFutures(found, code, ASYNC_FUTURE);

        if (ASYNC_IMPORT.matcher(code).find()) {
            addAsyncFutures(found, code, IMPORTED_ASYNC_FUTURE);
        }

        Matcher matcher = HTTP_CLIENT_BUILDER.matcher(code);

        while (matcher.find()) {
            Matcher executor = EXECUTOR_CALL.matcher(code).region(matcher.end(), findStatementEnd(code, matcher.end()));

            if (!executor.find()) {
                addFinding(found, code, matcher.start(), matcher.group());
            }
        }

        return found;
    }

    /**
     * Lists the main source folders of the modules, the folders of the root.
     *
     * @param root the root folder of the SC:R sources
     * @return the main source folders
     * @throws IOException if a folder cannot be listed
     */
    private static @NotNull List<@NotNull Path> findSourceFolders(@NotNull Path root) throws IOException {
        try (Stream<Path> modules = Files.list(root)) {
            return modules.map(module -> module.resolve(MAIN_SOURCES)).filter(Files::isDirectory).toList();
        }
    }

    private static boolean isChecked(@NotNull String relative) {
        if (!relative.endsWith(JAVA_SUFFIX)) {
            return false;
        }

        for (String allowed : ALLOWED) {
            if (relative.startsWith(allowed)) {
                return false;
            }
        }

        return true;
    }

    @Test
    void main_sources_create_threads_only_through_the_work_service() throws IOException {
        Path root = TestResourceUtils.getSourceRoot();
        List<String> found = new ArrayList<>();
        int checked = 0;

        for (Path folder : findSourceFolders(root)) {
            try (Stream<Path> files = Files.walk(folder)) {
                for (Path file : files.filter(Files::isRegularFile).toList()) {
                    String relative = root.relativize(file).toString().replace('\\', '/');

                    if (!isChecked(relative)) {
                        continue;
                    }

                    checked++;

                    for (String creation : findThreadCreations(removeComments(Files.readString(file, StandardCharsets.UTF_8)))) {
                        found.add(relative + ":" + creation);
                    }
                }
            }
        }

        Assertions.assertTrue(checked > 0, "no main source found under " + root);
        Assertions.assertEquals(List.of(), found, "threads created outside the engine's work service (org.fogofwarlabs.sc4j.base.work)");
    }

    @Test
    void find_thread_creations_should_find_default_executors_and_skip_given_ones() {
        String code = String.join("\n",
                                  "import java.util.Timer;",
                                  "class Sample extends Thread {",
                                  "    Object a = CompletableFuture.supplyAsync(() -> compute(1, 2));",
                                  "    Object b = CompletableFuture.runAsync(task, lane);",
                                  "    Object c = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();",
                                  "    Object d = HttpClient.newBuilder().executor(lane).build();",
                                  "    Object e = new Timer(\"name\");",
                                  "    Object f = new java.util.Timer();",
                                  "    Object g = HttpClient.newHttpClient();",
                                  "    Object h = new ThreadLocal<>();",
                                  "}");

        Assertions.assertEquals(List.of("2: extends Thread", "8: new java.util.Timer(", "9: HttpClient.newHttpClient(", "7: new Timer(",
                                        "3: CompletableFuture.supplyAsync(", "5: HttpClient.newBuilder()"),
                                findThreadCreations(code));
    }

    @Test
    void find_thread_creations_should_skip_a_timer_of_another_type() {
        String code = String.join("\n",
                                  "class Sample {",
                                  "    Object timer = new Timer(owner, id, callback);",
                                  "    Thread.Builder builder = null;",
                                  "}");

        Assertions.assertEquals(List.of(), findThreadCreations(code));
    }

    @Test
    void find_thread_creations_should_find_imported_futures_and_timers() {
        String code = String.join("\n",
                                  "import static java.util.concurrent.CompletableFuture.supplyAsync;",
                                  "import java.util.*;",
                                  "class Sample {",
                                  "    Object a = supplyAsync(() -> compute(1, 2));",
                                  "    Object b = supplyAsync(task, lane);",
                                  "    Object c = new Timer();",
                                  "    Object d = other.supplyAsync(task);",
                                  "}");

        Assertions.assertEquals(List.of("6: new Timer(", "4: supplyAsync("), findThreadCreations(code));
    }

    @Test
    void find_thread_creations_should_skip_a_timer_imported_by_name_from_another_package() {
        String code = String.join("\n",
                                  "import java.util.*;",
                                  "import org.example.Timer;",
                                  "class Sample {",
                                  "    Object timer = new Timer(owner, id, callback);",
                                  "    Object future = supplyAsync(task);",
                                  "}");

        Assertions.assertEquals(List.of(), findThreadCreations(code));
    }
}
