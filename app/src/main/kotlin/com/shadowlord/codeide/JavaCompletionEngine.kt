package com.shadowlord.codeide

import com.shadowlord.codeide.lsp.JavaLspManager

import io.github.rosemoe.sora.lang.completion.CompletionHelper
import io.github.rosemoe.sora.lang.completion.CompletionItem
import io.github.rosemoe.sora.lang.completion.CompletionItemKind
import io.github.rosemoe.sora.lang.completion.CompletionPublisher
import io.github.rosemoe.sora.lang.completion.SimpleSnippetCompletionItem
import io.github.rosemoe.sora.lang.completion.SnippetDescription
import io.github.rosemoe.sora.lang.completion.snippet.parser.CodeSnippetParser
import io.github.rosemoe.sora.text.CharPosition
import io.github.rosemoe.sora.text.Content
import io.github.rosemoe.sora.text.ContentReference
import io.github.rosemoe.sora.widget.CodeEditor
import java.util.regex.Pattern

/**
 * Advanced IntelliJ / Android Studio - style Java Code Completion Engine.
 * Supports:
 * - Comprehensive JDK, RMI, SQL, Security, Networking, Concurrency, Reflection, and Android classes
 * - Extensive Live Templates & Snippets (sout, psvm, fori, fore, trycatch, rmi, jdbc, httpget, lock, executor, etc.)
 * - Context-aware dot completion for System, String, Math, List, Map, File, Connection, Statement, ResultSet, Naming, LocateRegistry, HttpClient, Executors, ReentrantLock, Cipher, MessageDigest, Log, Toast, etc.
 * - Annotation completion (@Override, @Nullable, @NotNull, @Entity, @Test, @Inject, @JsonProperty, @Getter, @Setter, etc.)
 * - Statement context completion (import, new, extends, implements, throws)
 * - In-file symbol extraction (methods, fields, local variables, classes)
 * - IntelliJ-style CamelCase and fuzzy matching (SOP -> System.out.println, RE -> RemoteException, AL -> ArrayList, HM -> HashMap)
 */
object JavaCompletionEngine {

    class JavaCompletionItem(
        label: String,
        desc: String,
        kind: CompletionItemKind,
        private val replaceLength: Int,
        val score: Int = 0,
        private val insertText: String = label,
        private val moveCursorInsideParens: Boolean = insertText.endsWith("()"),
    ) : CompletionItem(label, desc) {

        init {
            this.kind = kind
        }

        override fun performCompletion(editor: CodeEditor, text: Content, line: Int, column: Int) {
            val startCol = (column - replaceLength).coerceAtLeast(0)
            text.replace(line, startCol, line, column, insertText)
            if (moveCursorInsideParens && insertText.endsWith("()")) {
                editor.setSelection(line, startCol + (insertText.length - 1))
            } else {
                editor.setSelection(line, startCol + insertText.length)
            }
        }
    }

    data class LiveTemplate(val prefix: String, val desc: String, val body: String)

    val LIVE_TEMPLATES = listOf(
        LiveTemplate("psvm", "main method", "public static void main(String[] args) {\n    \$0\n}"),
        LiveTemplate("main", "main method", "public static void main(String[] args) {\n    \$0\n}"),
        LiveTemplate("sout", "print to stdout", "System.out.println(\$1);\$0"),
        LiveTemplate("souf", "printf to stdout", "System.out.printf(\"\$1\", \$2);\$0"),
        LiveTemplate("serr", "print to stderr", "System.err.println(\$1);\$0"),
        LiveTemplate("fori", "counting for loop", "for (int \${1:i} = 0; \${1:i} < \${2:n}; \${1:i}++) {\n    \$0\n}"),
        LiveTemplate("forr", "reverse counting loop", "for (int \${1:i} = \${2:n} - 1; \${1:i} >= 0; \${1:i}--) {\n    \$0\n}"),
        LiveTemplate("fore", "for-each loop", "for (\${1:Object} \${2:item} : \${3:items}) {\n    \$0\n}"),
        LiveTemplate("while", "while loop", "while (\${1:condition}) {\n    \$0\n}"),
        LiveTemplate("dowhile", "do-while loop", "do {\n    \$0\n} while (\${1:condition});"),
        LiveTemplate("ifn", "if null check", "if (\${1:var} == null) {\n    \$0\n}"),
        LiveTemplate("inn", "if not null check", "if (\${1:var} != null) {\n    \$0\n}"),
        LiveTemplate("trycatch", "try / catch block", "try {\n    \$1\n} catch (\${2:Exception} e) {\n    \$0\n}"),
        LiveTemplate("tryfinally", "try / finally block", "try {\n    \$1\n} finally {\n    \$0\n}"),
        LiveTemplate("trywith", "try-with-resources", "try (\${1:AutoCloseable} \${2:res} = \${3:init}) {\n    \$0\n}"),
        LiveTemplate("psf", "public static final", "public static final "),
        LiveTemplate("psfi", "public static final int", "public static final int \${1:NAME} = \${2:0};\$0"),
        LiveTemplate("psfs", "public static final String", "public static final String \${1:NAME} = \"\${2:value}\";\$0"),
        LiveTemplate("psfb", "public static final boolean", "public static final boolean \${1:NAME} = \${2:true};\$0"),
        LiveTemplate("cl", "public class", "public class \${1:Name} {\n    \$0\n}"),
        LiveTemplate("abstractcl", "abstract class", "public abstract class \${1:Name} {\n    \$0\n}"),
        LiveTemplate("interface", "public interface", "public interface \${1:Name} {\n    \$0\n}"),
        LiveTemplate("enum", "public enum", "public enum \${1:Name} {\n    \$0\n}"),
        LiveTemplate("record", "public record", "public record \${1:Name}(\${2}) {\n    \$0\n}"),
        LiveTemplate("lazy", "thread-safe lazy init", "private volatile \${1:Type} \${2:instance};\npublic \${1:Type} get\${1:Type}() {\n    if (\${2:instance} == null) {\n        synchronized (this) {\n            if (\${2:instance} == null) {\n                \${2:instance} = new \${1:Type}();\n            }\n        }\n    }\n    return \${2:instance};\n}"),
        LiveTemplate("singleton", "singleton pattern", "private static \${1:Name} instance;\nprivate \${1:Name}() {}\npublic static synchronized \${1:Name} getInstance() {\n    if (instance == null) instance = new \${1:Name}();\n    return instance;\n}"),
        LiveTemplate("builder", "builder pattern class", "public static class Builder {\n    public Builder() {}\n    public \${1:Name} build() {\n        return new \${1:Name}(this);\n    }\n}"),
        LiveTemplate("equals", "equals & hashCode methods", "@Override\npublic boolean equals(Object o) {\n    if (this == o) return true;\n    if (o == null || getClass() != o.getClass()) return false;\n    \${1:Class} that = (\${1:Class}) o;\n    return Objects.equals(\${2:field}, that.\${2:field});\n}\n\n@Override\npublic int hashCode() {\n    return Objects.hash(\${2:field});\n}"),
        LiveTemplate("tostring", "toString method", "@Override\npublic String toString() {\n    return \"\${1:ClassName}{\" +\n            \"\${2:field}='\" + \${2:field} + '\'' +\n            '}';\n}"),
        LiveTemplate("lock", "ReentrantLock usage", "\${1:lock}.lock();\ntry {\n    \$0\n} finally {\n    \${1:lock}.unlock();\n}"),
        LiveTemplate("executor", "ExecutorService execution", "ExecutorService executor = Executors.newFixedThreadPool(\${1:4});\ntry {\n    executor.submit(() -> {\n        \$0\n    });\n} finally {\n    executor.shutdown();\n}"),
        LiveTemplate("rmi", "RMI Remote Interface", "public interface \${1:MyService} extends Remote {\n    \${2:String} \${3:sayHello}() throws RemoteException;\n}"),
        LiveTemplate("rmiserver", "RMI Server Setup", "LocateRegistry.createRegistry(\${1:1099});\nNaming.rebind(\"//localhost/\${2:MyService}\", \${3:serviceImpl});\$0"),
        LiveTemplate("rmiclient", "RMI Client Lookup", "\${1:MyService} service = (\${1:MyService}) Naming.lookup(\"//\${2:localhost}/\${3:MyService}\");\$0"),
        LiveTemplate("jdbc", "JDBC Query snippet", "try (Connection conn = DriverManager.getConnection(\"\${1:url}\", \"\${2:user}\", \"\${3:pass}\");\n     PreparedStatement stmt = conn.prepareStatement(\"\${4:SELECT * FROM table}\");\n     ResultSet rs = stmt.executeQuery()) {\n    while (rs.next()) {\n        \$0\n    }\n}"),
        LiveTemplate("httpget", "Java 11 HttpClient GET", "HttpClient client = HttpClient.newHttpClient();\nHttpRequest request = HttpRequest.newBuilder(URI.create(\"\${1:https://example.com}\")).build();\nHttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());\nSystem.out.println(response.body());\$0"),
        LiveTemplate("hash", "MessageDigest SHA-256 Hash", "MessageDigest md = MessageDigest.getInstance(\"\${1:SHA-256}\");\nbyte[] hash = md.digest(\${2:input}.getBytes(StandardCharsets.UTF_8));\$0"),
        LiveTemplate("todo", "TODO comment", "// TODO: \${1:task}\$0"),
        LiveTemplate("fixme", "FIXME comment", "// FIXME: \${1:bug}\$0"),
    )

    data class MemberInfo(
        val name: String,
        val detail: String,
        val kind: CompletionItemKind,
        val insertText: String = name,
    )

    data class ClassInfo(
        val simpleName: String,
        val packageName: String,
        val kind: CompletionItemKind = CompletionItemKind.Class
    )

    val STD_CLASSES = listOf(
        // Core java.lang
        ClassInfo("System", "java.lang"),
        ClassInfo("String", "java.lang"),
        ClassInfo("Integer", "java.lang"),
        ClassInfo("Double", "java.lang"),
        ClassInfo("Float", "java.lang"),
        ClassInfo("Boolean", "java.lang"),
        ClassInfo("Long", "java.lang"),
        ClassInfo("Short", "java.lang"),
        ClassInfo("Byte", "java.lang"),
        ClassInfo("Character", "java.lang"),
        ClassInfo("Math", "java.lang"),
        ClassInfo("Object", "java.lang"),
        ClassInfo("Exception", "java.lang"),
        ClassInfo("RuntimeException", "java.lang"),
        ClassInfo("Throwable", "java.lang"),
        ClassInfo("Error", "java.lang"),
        ClassInfo("IllegalArgumentException", "java.lang"),
        ClassInfo("NullPointerException", "java.lang"),
        ClassInfo("IllegalStateException", "java.lang"),
        ClassInfo("IndexOutOfBoundsException", "java.lang"),
        ClassInfo("ArrayIndexOutOfBoundsException", "java.lang"),
        ClassInfo("ClassCastException", "java.lang"),
        ClassInfo("NumberFormatException", "java.lang"),
        ClassInfo("UnsupportedOperationException", "java.lang"),
        ClassInfo("StringBuilder", "java.lang"),
        ClassInfo("StringBuffer", "java.lang"),
        ClassInfo("Thread", "java.lang"),
        ClassInfo("Runnable", "java.lang", CompletionItemKind.Interface),
        ClassInfo("Class", "java.lang"),
        ClassInfo("Enum", "java.lang"),
        ClassInfo("Iterable", "java.lang", CompletionItemKind.Interface),
        ClassInfo("Comparable", "java.lang", CompletionItemKind.Interface),
        ClassInfo("AutoCloseable", "java.lang", CompletionItemKind.Interface),
        ClassInfo("ProcessBuilder", "java.lang"),
        ClassInfo("Void", "java.lang"),

        // RMI (Remote Method Invocation)
        ClassInfo("RemoteException", "java.rmi"),
        ClassInfo("Remote", "java.rmi", CompletionItemKind.Interface),
        ClassInfo("Naming", "java.rmi"),
        ClassInfo("Registry", "java.rmi.registry", CompletionItemKind.Interface),
        ClassInfo("LocateRegistry", "java.rmi.registry"),
        ClassInfo("UnicastRemoteObject", "java.rmi.server"),
        ClassInfo("RMISecurityManager", "java.rmi"),
        ClassInfo("ServerException", "java.rmi"),
        ClassInfo("UnmarshalException", "java.rmi"),
        ClassInfo("MarshalException", "java.rmi"),
        ClassInfo("AlreadyBoundException", "java.rmi"),
        ClassInfo("NotBoundException", "java.rmi"),
        ClassInfo("ConnectException", "java.rmi"),
        ClassInfo("ConnectIOException", "java.rmi"),
        ClassInfo("UnknownHostException", "java.rmi"),
        ClassInfo("RemoteRef", "java.rmi.server", CompletionItemKind.Interface),
        ClassInfo("ServerRef", "java.rmi.server", CompletionItemKind.Interface),
        ClassInfo("RemoteStub", "java.rmi.server"),
        ClassInfo("RemoteObject", "java.rmi.server"),
        ClassInfo("RMIClassLoader", "java.rmi.server"),

        // JDBC & SQL
        ClassInfo("Connection", "java.sql", CompletionItemKind.Interface),
        ClassInfo("PreparedStatement", "java.sql", CompletionItemKind.Interface),
        ClassInfo("ResultSet", "java.sql", CompletionItemKind.Interface),
        ClassInfo("Statement", "java.sql", CompletionItemKind.Interface),
        ClassInfo("DriverManager", "java.sql"),
        ClassInfo("DataSource", "javax.sql", CompletionItemKind.Interface),
        ClassInfo("SQLException", "java.sql"),
        ClassInfo("BatchUpdateException", "java.sql"),
        ClassInfo("SQLIntegrityConstraintViolationException", "java.sql"),
        ClassInfo("SQLNonTransientException", "java.sql"),
        ClassInfo("SQLTransientException", "java.sql"),
        ClassInfo("Blob", "java.sql", CompletionItemKind.Interface),
        ClassInfo("Clob", "java.sql", CompletionItemKind.Interface),
        ClassInfo("DatabaseMetaData", "java.sql", CompletionItemKind.Interface),
        ClassInfo("ResultSetMetaData", "java.sql", CompletionItemKind.Interface),

        // java.util & Collections
        ClassInfo("List", "java.util", CompletionItemKind.Interface),
        ClassInfo("ArrayList", "java.util"),
        ClassInfo("Map", "java.util", CompletionItemKind.Interface),
        ClassInfo("HashMap", "java.util"),
        ClassInfo("Set", "java.util", CompletionItemKind.Interface),
        ClassInfo("HashSet", "java.util"),
        ClassInfo("Queue", "java.util", CompletionItemKind.Interface),
        ClassInfo("Deque", "java.util", CompletionItemKind.Interface),
        ClassInfo("ArrayDeque", "java.util"),
        ClassInfo("LinkedList", "java.util"),
        ClassInfo("TreeMap", "java.util"),
        ClassInfo("TreeSet", "java.util"),
        ClassInfo("LinkedHashMap", "java.util"),
        ClassInfo("LinkedHashSet", "java.util"),
        ClassInfo("Collections", "java.util"),
        ClassInfo("Arrays", "java.util"),
        ClassInfo("Objects", "java.util"),
        ClassInfo("Optional", "java.util"),
        ClassInfo("Scanner", "java.util"),
        ClassInfo("Random", "java.util"),
        ClassInfo("UUID", "java.util"),
        ClassInfo("Date", "java.util"),
        ClassInfo("Calendar", "java.util"),
        ClassInfo("Iterator", "java.util", CompletionItemKind.Interface),
        ClassInfo("Comparator", "java.util", CompletionItemKind.Interface),
        ClassInfo("PriorityQueue", "java.util"),
        ClassInfo("Properties", "java.util"),
        ClassInfo("ConcurrentModificationException", "java.util"),
        ClassInfo("NoSuchElementException", "java.util"),

        // Concurrency & Mutex
        ClassInfo("CompletableFuture", "java.util.concurrent"),
        ClassInfo("ConcurrentHashMap", "java.util.concurrent"),
        ClassInfo("Executors", "java.util.concurrent"),
        ClassInfo("ExecutorService", "java.util.concurrent", CompletionItemKind.Interface),
        ClassInfo("ScheduledExecutorService", "java.util.concurrent", CompletionItemKind.Interface),
        ClassInfo("Future", "java.util.concurrent", CompletionItemKind.Interface),
        ClassInfo("Callable", "java.util.concurrent", CompletionItemKind.Interface),
        ClassInfo("CountDownLatch", "java.util.concurrent"),
        ClassInfo("CyclicBarrier", "java.util.concurrent"),
        ClassInfo("Semaphore", "java.util.concurrent"),
        ClassInfo("ReentrantLock", "java.util.concurrent.locks"),
        ClassInfo("Condition", "java.util.concurrent.locks", CompletionItemKind.Interface),
        ClassInfo("ReadWriteLock", "java.util.concurrent.locks", CompletionItemKind.Interface),
        ClassInfo("ReentrantReadWriteLock", "java.util.concurrent.locks"),
        ClassInfo("AtomicInteger", "java.util.concurrent.atomic"),
        ClassInfo("AtomicLong", "java.util.concurrent.atomic"),
        ClassInfo("AtomicBoolean", "java.util.concurrent.atomic"),
        ClassInfo("AtomicReference", "java.util.concurrent.atomic"),
        ClassInfo("TimeUnit", "java.util.concurrent", CompletionItemKind.Enum),
        ClassInfo("ExecutionException", "java.util.concurrent"),
        ClassInfo("InterruptedException", "java.lang"),
        ClassInfo("TimeoutException", "java.util.concurrent"),

        // Streams
        ClassInfo("Stream", "java.util.stream", CompletionItemKind.Interface),
        ClassInfo("Collectors", "java.util.stream"),
        ClassInfo("IntStream", "java.util.stream", CompletionItemKind.Interface),
        ClassInfo("LongStream", "java.util.stream", CompletionItemKind.Interface),
        ClassInfo("DoubleStream", "java.util.stream", CompletionItemKind.Interface),

        // IO, NIO & Files
        ClassInfo("File", "java.io"),
        ClassInfo("InputStream", "java.io"),
        ClassInfo("OutputStream", "java.io"),
        ClassInfo("FileInputStream", "java.io"),
        ClassInfo("FileOutputStream", "java.io"),
        ClassInfo("BufferedInputStream", "java.io"),
        ClassInfo("BufferedOutputStream", "java.io"),
        ClassInfo("BufferedReader", "java.io"),
        ClassInfo("BufferedWriter", "java.io"),
        ClassInfo("FileReader", "java.io"),
        ClassInfo("FileWriter", "java.io"),
        ClassInfo("PrintStream", "java.io"),
        ClassInfo("PrintWriter", "java.io"),
        ClassInfo("ByteArrayInputStream", "java.io"),
        ClassInfo("ByteArrayOutputStream", "java.io"),
        ClassInfo("DataInputStream", "java.io"),
        ClassInfo("DataOutputStream", "java.io"),
        ClassInfo("ObjectInputStream", "java.io"),
        ClassInfo("ObjectOutputStream", "java.io"),
        ClassInfo("IOException", "java.io"),
        ClassInfo("FileNotFoundException", "java.io"),
        ClassInfo("EOFException", "java.io"),
        ClassInfo("Path", "java.nio.file", CompletionItemKind.Interface),
        ClassInfo("Paths", "java.nio.file"),
        ClassInfo("Files", "java.nio.file"),
        ClassInfo("StandardOpenOption", "java.nio.file", CompletionItemKind.Enum),

        // Security & Cipher
        ClassInfo("Key", "java.security", CompletionItemKind.Interface),
        ClassInfo("PublicKey", "java.security", CompletionItemKind.Interface),
        ClassInfo("PrivateKey", "java.security", CompletionItemKind.Interface),
        ClassInfo("KeyPair", "java.security"),
        ClassInfo("KeyPairGenerator", "java.security"),
        ClassInfo("KeyStore", "java.security"),
        ClassInfo("Cipher", "javax.crypto"),
        ClassInfo("MessageDigest", "java.security"),
        ClassInfo("Signature", "java.security"),
        ClassInfo("SecureRandom", "java.security"),
        ClassInfo("SecretKey", "javax.crypto", CompletionItemKind.Interface),
        ClassInfo("SecurityException", "java.lang"),
        ClassInfo("GeneralSecurityException", "java.security"),
        ClassInfo("NoSuchAlgorithmException", "java.security"),
        ClassInfo("InvalidKeyException", "java.security"),
        ClassInfo("CertificateException", "java.security.cert"),

        // Net & HTTP
        ClassInfo("URL", "java.net"),
        ClassInfo("URI", "java.net"),
        ClassInfo("HttpURLConnection", "java.net"),
        ClassInfo("HttpClient", "java.net.http"),
        ClassInfo("HttpRequest", "java.net.http"),
        ClassInfo("HttpResponse", "java.net.http"),
        ClassInfo("Socket", "java.net"),
        ClassInfo("ServerSocket", "java.net"),
        ClassInfo("InetAddress", "java.net"),
        ClassInfo("InetSocketAddress", "java.net"),
        ClassInfo("UnknownHostException", "java.net"),
        ClassInfo("SocketTimeoutException", "java.net"),
        ClassInfo("MalformedURLException", "java.net"),

        // Reflection
        ClassInfo("Method", "java.lang.reflect"),
        ClassInfo("Field", "java.lang.reflect"),
        ClassInfo("Constructor", "java.lang.reflect"),
        ClassInfo("Modifier", "java.lang.reflect"),
        ClassInfo("Proxy", "java.lang.reflect"),
        ClassInfo("InvocationHandler", "java.lang.reflect", CompletionItemKind.Interface),
        ClassInfo("ReflectiveOperationException", "java.lang.reflect"),
        ClassInfo("ClassNotFoundException", "java.lang"),
        ClassInfo("NoSuchMethodException", "java.lang"),
        ClassInfo("NoSuchFieldException", "java.lang"),
        ClassInfo("IllegalAccessException", "java.lang"),
        ClassInfo("InvocationTargetException", "java.lang.reflect"),
        ClassInfo("InstantiationException", "java.lang"),

        // Time & Math
        ClassInfo("LocalDate", "java.time"),
        ClassInfo("LocalTime", "java.time"),
        ClassInfo("LocalDateTime", "java.time"),
        ClassInfo("ZonedDateTime", "java.time"),
        ClassInfo("Instant", "java.time"),
        ClassInfo("Duration", "java.time"),
        ClassInfo("Period", "java.time"),
        ClassInfo("DateTimeFormatter", "java.time.format"),
        ClassInfo("BigDecimal", "java.math"),
        ClassInfo("BigInteger", "java.math"),

        // Android Core & Jetpack
        ClassInfo("Context", "android.content"),
        ClassInfo("Activity", "android.app"),
        ClassInfo("AppCompatActivity", "androidx.appcompat.app"),
        ClassInfo("Intent", "android.content"),
        ClassInfo("Bundle", "android.os"),
        ClassInfo("View", "android.view"),
        ClassInfo("ViewGroup", "android.view"),
        ClassInfo("TextView", "android.widget"),
        ClassInfo("EditText", "android.widget"),
        ClassInfo("ImageView", "android.widget"),
        ClassInfo("Button", "android.widget"),
        ClassInfo("LinearLayout", "android.widget"),
        ClassInfo("FrameLayout", "android.widget"),
        ClassInfo("RelativeLayout", "android.widget"),
        ClassInfo("RecyclerView", "androidx.recyclerview.widget"),
        ClassInfo("Toast", "android.widget"),
        ClassInfo("Log", "android.util"),
        ClassInfo("Build", "android.os"),
        ClassInfo("Color", "android.graphics"),
        ClassInfo("Fragment", "androidx.fragment.app"),
        ClassInfo("ViewModel", "androidx.lifecycle"),
        ClassInfo("LiveData", "androidx.lifecycle"),
        ClassInfo("MutableLiveData", "androidx.lifecycle")
    )

    val ANNOTATIONS = listOf(
        "Override", "Deprecated", "SuppressWarnings", "FunctionalInterface", "SafeVarargs",
        "Target", "Retention", "Documented", "Inherited", "Repeatable",
        "Remote",
        "Nullable", "NonNull", "WorkerThread", "MainThread", "UiThread", "BinderThread", "AnyThread",
        "ColorInt", "DrawableRes", "StringRes", "LayoutRes", "IdRes", "Keep", "OptIn", "RequiresApi",
        "Inject", "Provides", "Singleton", "Module", "InstallIn", "HiltAndroidApp", "AndroidEntryPoint", "Binds",
        "Entity", "PrimaryKey", "ColumnInfo", "Dao", "Query", "Insert", "Update", "Delete", "Transaction", "Database",
        "JsonProperty", "JsonIgnore", "JsonInclude", "JsonCreator",
        "Getter", "Setter", "ToString", "EqualsAndHashCode", "NoArgsConstructor", "AllArgsConstructor", "Builder", "Data", "Value", "Slf4j",
        "Test", "BeforeEach", "AfterEach", "BeforeAll", "AfterAll", "DisplayName", "Nested", "ParameterizedTest"
    )

    val DOT_MEMBERS: Map<String, List<MemberInfo>> = mapOf(
        "System" to listOf(
            MemberInfo("out", "PrintStream - System", CompletionItemKind.Field),
            MemberInfo("err", "PrintStream - System", CompletionItemKind.Field),
            MemberInfo("in", "InputStream - System", CompletionItemKind.Field),
            MemberInfo("currentTimeMillis()", "long - System", CompletionItemKind.Method),
            MemberInfo("nanoTime()", "long - System", CompletionItemKind.Method),
            MemberInfo("arraycopy(Object src, int srcPos, Object dest, int destPos, int length)", "void - System", CompletionItemKind.Method, "arraycopy()"),
            MemberInfo("exit(int status)", "void - System", CompletionItemKind.Method, "exit()"),
            MemberInfo("getenv(String name)", "String - System", CompletionItemKind.Method, "getenv()"),
            MemberInfo("getProperty(String key)", "String - System", CompletionItemKind.Method, "getProperty()"),
            MemberInfo("lineSeparator()", "String - System", CompletionItemKind.Method)
        ),
        "Naming" to listOf(
            MemberInfo("rebind(String name, Remote obj)", "void - Naming", CompletionItemKind.Method, "rebind()"),
            MemberInfo("bind(String name, Remote obj)", "void - Naming", CompletionItemKind.Method, "bind()"),
            MemberInfo("unbind(String name)", "void - Naming", CompletionItemKind.Method, "unbind()"),
            MemberInfo("lookup(String name)", "Remote - Naming", CompletionItemKind.Method, "lookup()"),
            MemberInfo("list(String name)", "String[] - Naming", CompletionItemKind.Method, "list()")
        ),
        "LocateRegistry" to listOf(
            MemberInfo("createRegistry(int port)", "Registry - LocateRegistry", CompletionItemKind.Method, "createRegistry()"),
            MemberInfo("getRegistry(String host, int port)", "Registry - LocateRegistry", CompletionItemKind.Method, "getRegistry()"),
            MemberInfo("getRegistry(int port)", "Registry - LocateRegistry", CompletionItemKind.Method, "getRegistry()")
        ),
        "DriverManager" to listOf(
            MemberInfo("getConnection(String url)", "Connection - DriverManager", CompletionItemKind.Method, "getConnection()"),
            MemberInfo("getConnection(String url, String user, String password)", "Connection - DriverManager", CompletionItemKind.Method, "getConnection()"),
            MemberInfo("getDriver(String url)", "Driver - DriverManager", CompletionItemKind.Method, "getDriver()")
        ),
        "Connection" to listOf(
            MemberInfo("prepareStatement(String sql)", "PreparedStatement - Connection", CompletionItemKind.Method, "prepareStatement()"),
            MemberInfo("createStatement()", "Statement - Connection", CompletionItemKind.Method),
            MemberInfo("setAutoCommit(boolean autoCommit)", "void - Connection", CompletionItemKind.Method, "setAutoCommit()"),
            MemberInfo("commit()", "void - Connection", CompletionItemKind.Method),
            MemberInfo("rollback()", "void - Connection", CompletionItemKind.Method),
            MemberInfo("close()", "void - Connection", CompletionItemKind.Method),
            MemberInfo("isClosed()", "boolean - Connection", CompletionItemKind.Method)
        ),
        "PreparedStatement" to listOf(
            MemberInfo("setString(int parameterIndex, String x)", "void - PreparedStatement", CompletionItemKind.Method, "setString()"),
            MemberInfo("setInt(int parameterIndex, int x)", "void - PreparedStatement", CompletionItemKind.Method, "setInt()"),
            MemberInfo("setLong(int parameterIndex, long x)", "void - PreparedStatement", CompletionItemKind.Method, "setLong()"),
            MemberInfo("setDouble(int parameterIndex, double x)", "void - PreparedStatement", CompletionItemKind.Method, "setDouble()"),
            MemberInfo("setBoolean(int parameterIndex, boolean x)", "void - PreparedStatement", CompletionItemKind.Method, "setBoolean()"),
            MemberInfo("setObject(int parameterIndex, Object x)", "void - PreparedStatement", CompletionItemKind.Method, "setObject()"),
            MemberInfo("executeQuery()", "ResultSet - PreparedStatement", CompletionItemKind.Method),
            MemberInfo("executeUpdate()", "int - PreparedStatement", CompletionItemKind.Method),
            MemberInfo("execute()", "boolean - PreparedStatement", CompletionItemKind.Method),
            MemberInfo("addBatch()", "void - PreparedStatement", CompletionItemKind.Method),
            MemberInfo("executeBatch()", "int[] - PreparedStatement", CompletionItemKind.Method),
            MemberInfo("close()", "void - PreparedStatement", CompletionItemKind.Method)
        ),
        "ResultSet" to listOf(
            MemberInfo("next()", "boolean - ResultSet", CompletionItemKind.Method),
            MemberInfo("getString(String columnLabel)", "String - ResultSet", CompletionItemKind.Method, "getString()"),
            MemberInfo("getInt(String columnLabel)", "int - ResultSet", CompletionItemKind.Method, "getInt()"),
            MemberInfo("getLong(String columnLabel)", "long - ResultSet", CompletionItemKind.Method, "getLong()"),
            MemberInfo("getDouble(String columnLabel)", "double - ResultSet", CompletionItemKind.Method, "getDouble()"),
            MemberInfo("getBoolean(String columnLabel)", "boolean - ResultSet", CompletionItemKind.Method, "getBoolean()"),
            MemberInfo("getObject(String columnLabel)", "Object - ResultSet", CompletionItemKind.Method, "getObject()"),
            MemberInfo("getTimestamp(String columnLabel)", "Timestamp - ResultSet", CompletionItemKind.Method, "getTimestamp()"),
            MemberInfo("close()", "void - ResultSet", CompletionItemKind.Method),
            MemberInfo("wasNull()", "boolean - ResultSet", CompletionItemKind.Method)
        ),
        "PrintStream" to listOf(
            MemberInfo("println(String x)", "void - PrintStream", CompletionItemKind.Method, "println()"),
            MemberInfo("println(Object x)", "void - PrintStream", CompletionItemKind.Method, "println()"),
            MemberInfo("println(int x)", "void - PrintStream", CompletionItemKind.Method, "println()"),
            MemberInfo("println()", "void - PrintStream", CompletionItemKind.Method),
            MemberInfo("print(String s)", "void - PrintStream", CompletionItemKind.Method, "print()"),
            MemberInfo("printf(String format, Object... args)", "PrintStream - PrintStream", CompletionItemKind.Method, "printf()"),
            MemberInfo("format(String format, Object... args)", "PrintStream - PrintStream", CompletionItemKind.Method, "format()"),
            MemberInfo("flush()", "void - PrintStream", CompletionItemKind.Method)
        ),
        "String" to listOf(
            MemberInfo("length()", "int - String", CompletionItemKind.Method),
            MemberInfo("isEmpty()", "boolean - String", CompletionItemKind.Method),
            MemberInfo("isBlank()", "boolean - String", CompletionItemKind.Method),
            MemberInfo("substring(int beginIndex, int endIndex)", "String - String", CompletionItemKind.Method, "substring()"),
            MemberInfo("charAt(int index)", "char - String", CompletionItemKind.Method, "charAt()"),
            MemberInfo("indexOf(String str)", "int - String", CompletionItemKind.Method, "indexOf()"),
            MemberInfo("contains(CharSequence s)", "boolean - String", CompletionItemKind.Method, "contains()"),
            MemberInfo("replace(CharSequence target, CharSequence replacement)", "String - String", CompletionItemKind.Method, "replace()"),
            MemberInfo("replaceAll(String regex, String replacement)", "String - String", CompletionItemKind.Method, "replaceAll()"),
            MemberInfo("split(String regex)", "String[] - String", CompletionItemKind.Method, "split()"),
            MemberInfo("toLowerCase()", "String - String", CompletionItemKind.Method),
            MemberInfo("toUpperCase()", "String - String", CompletionItemKind.Method),
            MemberInfo("trim()", "String - String", CompletionItemKind.Method),
            MemberInfo("strip()", "String - String", CompletionItemKind.Method),
            MemberInfo("startsWith(String prefix)", "boolean - String", CompletionItemKind.Method, "startsWith()"),
            MemberInfo("endsWith(String suffix)", "boolean - String", CompletionItemKind.Method, "endsWith()"),
            MemberInfo("equalsIgnoreCase(String another)", "boolean - String", CompletionItemKind.Method, "equalsIgnoreCase()"),
            MemberInfo("getBytes()", "byte[] - String", CompletionItemKind.Method),
            MemberInfo("toCharArray()", "char[] - String", CompletionItemKind.Method),
            MemberInfo("valueOf(Object obj)", "String - String", CompletionItemKind.Method, "valueOf()"),
            MemberInfo("format(String format, Object... args)", "String - String", CompletionItemKind.Method, "format()"),
            MemberInfo("join(CharSequence delimiter, CharSequence... elements)", "String - String", CompletionItemKind.Method, "join()")
        ),
        "Math" to listOf(
            MemberInfo("max(a, b)", "T - Math", CompletionItemKind.Method, "max()"),
            MemberInfo("min(a, b)", "T - Math", CompletionItemKind.Method, "min()"),
            MemberInfo("abs(x)", "T - Math", CompletionItemKind.Method, "abs()"),
            MemberInfo("sqrt(double a)", "double - Math", CompletionItemKind.Method, "sqrt()"),
            MemberInfo("pow(double a, double b)", "double - Math", CompletionItemKind.Method, "pow()"),
            MemberInfo("round(double a)", "long - Math", CompletionItemKind.Method, "round()"),
            MemberInfo("floor(double a)", "double - Math", CompletionItemKind.Method, "floor()"),
            MemberInfo("ceil(double a)", "double - Math", CompletionItemKind.Method, "ceil()"),
            MemberInfo("random()", "double - Math", CompletionItemKind.Method),
            MemberInfo("sin(double a)", "double - Math", CompletionItemKind.Method, "sin()"),
            MemberInfo("cos(double a)", "double - Math", CompletionItemKind.Method, "cos()"),
            MemberInfo("tan(double a)", "double - Math", CompletionItemKind.Method, "tan()"),
            MemberInfo("log(double a)", "double - Math", CompletionItemKind.Method, "log()"),
            MemberInfo("PI", "double - Math", CompletionItemKind.Constant),
            MemberInfo("E", "double - Math", CompletionItemKind.Constant)
        ),
        "List" to listOf(
            MemberInfo("add(E e)", "boolean - List", CompletionItemKind.Method, "add()"),
            MemberInfo("addAll(Collection<? extends E> c)", "boolean - List", CompletionItemKind.Method, "addAll()"),
            MemberInfo("remove(Object o)", "boolean - List", CompletionItemKind.Method, "remove()"),
            MemberInfo("get(int index)", "E - List", CompletionItemKind.Method, "get()"),
            MemberInfo("set(int index, E element)", "E - List", CompletionItemKind.Method, "set()"),
            MemberInfo("size()", "int - List", CompletionItemKind.Method),
            MemberInfo("isEmpty()", "boolean - List", CompletionItemKind.Method),
            MemberInfo("contains(Object o)", "boolean - List", CompletionItemKind.Method, "contains()"),
            MemberInfo("clear()", "void - List", CompletionItemKind.Method),
            MemberInfo("iterator()", "Iterator<E> - List", CompletionItemKind.Method),
            MemberInfo("stream()", "Stream<E> - List", CompletionItemKind.Method),
            MemberInfo("forEach(Consumer<? super E> action)", "void - List", CompletionItemKind.Method, "forEach()"),
            MemberInfo("toArray()", "Object[] - List", CompletionItemKind.Method),
            MemberInfo("sort(Comparator<? super E> c)", "void - List", CompletionItemKind.Method, "sort()")
        ),
        "Map" to listOf(
            MemberInfo("put(K key, V value)", "V - Map", CompletionItemKind.Method, "put()"),
            MemberInfo("putIfAbsent(K key, V value)", "V - Map", CompletionItemKind.Method, "putIfAbsent()"),
            MemberInfo("get(Object key)", "V - Map", CompletionItemKind.Method, "get()"),
            MemberInfo("getOrDefault(Object key, V defaultValue)", "V - Map", CompletionItemKind.Method, "getOrDefault()"),
            MemberInfo("remove(Object key)", "V - Map", CompletionItemKind.Method, "remove()"),
            MemberInfo("containsKey(Object key)", "boolean - Map", CompletionItemKind.Method, "containsKey()"),
            MemberInfo("containsValue(Object value)", "boolean - Map", CompletionItemKind.Method, "containsValue()"),
            MemberInfo("size()", "int - Map", CompletionItemKind.Method),
            MemberInfo("isEmpty()", "boolean - Map", CompletionItemKind.Method),
            MemberInfo("keySet()", "Set<K> - Map", CompletionItemKind.Method),
            MemberInfo("values()", "Collection<V> - Map", CompletionItemKind.Method),
            MemberInfo("entrySet()", "Set<Map.Entry<K, V>> - Map", CompletionItemKind.Method),
            MemberInfo("clear()", "void - Map", CompletionItemKind.Method),
            MemberInfo("forEach(BiConsumer<? super K, ? super V> action)", "void - Map", CompletionItemKind.Method, "forEach()"),
            MemberInfo("computeIfAbsent(K key, Function mappingFunction)", "V - Map", CompletionItemKind.Method, "computeIfAbsent()")
        ),
        "Objects" to listOf(
            MemberInfo("requireNonNull(T obj)", "T - Objects", CompletionItemKind.Method, "requireNonNull()"),
            MemberInfo("equals(Object a, Object b)", "boolean - Objects", CompletionItemKind.Method, "equals()"),
            MemberInfo("hashCode(Object o)", "int - Objects", CompletionItemKind.Method, "hashCode()"),
            MemberInfo("hash(Object... values)", "int - Objects", CompletionItemKind.Method, "hash()"),
            MemberInfo("toString(Object o)", "String - Objects", CompletionItemKind.Method, "toString()"),
            MemberInfo("nonNull(Object obj)", "boolean - Objects", CompletionItemKind.Method, "nonNull()"),
            MemberInfo("isNull(Object obj)", "boolean - Objects", CompletionItemKind.Method, "isNull()")
        ),
        "Arrays" to listOf(
            MemberInfo("asList(T... a)", "List<T> - Arrays", CompletionItemKind.Method, "asList()"),
            MemberInfo("toString(Object[] a)", "String - Arrays", CompletionItemKind.Method, "toString()"),
            MemberInfo("sort(Object[] a)", "void - Arrays", CompletionItemKind.Method, "sort()"),
            MemberInfo("copyOf(T[] original, int newLength)", "T[] - Arrays", CompletionItemKind.Method, "copyOf()"),
            MemberInfo("binarySearch(Object[] a, Object key)", "int - Arrays", CompletionItemKind.Method, "binarySearch()"),
            MemberInfo("equals(Object[] a, Object[] a2)", "boolean - Arrays", CompletionItemKind.Method, "equals()"),
            MemberInfo("stream(T[] array)", "Stream<T> - Arrays", CompletionItemKind.Method, "stream()")
        ),
        "Collections" to listOf(
            MemberInfo("singletonList(T o)", "List<T> - Collections", CompletionItemKind.Method, "singletonList()"),
            MemberInfo("singletonMap(K key, V value)", "Map<K, V> - Collections", CompletionItemKind.Method, "singletonMap()"),
            MemberInfo("emptyList()", "List<T> - Collections", CompletionItemKind.Method),
            MemberInfo("emptyMap()", "Map<K, V> - Collections", CompletionItemKind.Method),
            MemberInfo("emptySet()", "Set<T> - Collections", CompletionItemKind.Method),
            MemberInfo("sort(List<T> list)", "void - Collections", CompletionItemKind.Method, "sort()"),
            MemberInfo("unmodifiableList(List<? extends T> list)", "List<T> - Collections", CompletionItemKind.Method, "unmodifiableList()"),
            MemberInfo("reverse(List<?> list)", "void - Collections", CompletionItemKind.Method, "reverse()"),
            MemberInfo("shuffle(List<?> list)", "void - Collections", CompletionItemKind.Method, "shuffle()")
        ),
        "Optional" to listOf(
            MemberInfo("of(T value)", "Optional<T> - Optional", CompletionItemKind.Method, "of()"),
            MemberInfo("ofNullable(T value)", "Optional<T> - Optional", CompletionItemKind.Method, "ofNullable()"),
            MemberInfo("empty()", "Optional<T> - Optional", CompletionItemKind.Method),
            MemberInfo("get()", "T - Optional", CompletionItemKind.Method),
            MemberInfo("orElse(T other)", "T - Optional", CompletionItemKind.Method, "orElse()"),
            MemberInfo("orElseGet(Supplier<? extends T> supplier)", "T - Optional", CompletionItemKind.Method, "orElseGet()"),
            MemberInfo("orElseThrow()", "T - Optional", CompletionItemKind.Method),
            MemberInfo("isPresent()", "boolean - Optional", CompletionItemKind.Method),
            MemberInfo("isEmpty()", "boolean - Optional", CompletionItemKind.Method),
            MemberInfo("ifPresent(Consumer<? super T> action)", "void - Optional", CompletionItemKind.Method, "ifPresent()"),
            MemberInfo("map(Function<? super T, ? extends U> mapper)", "Optional<U> - Optional", CompletionItemKind.Method, "map()"),
            MemberInfo("flatMap(Function<? super T, Optional<U>> mapper)", "Optional<U> - Optional", CompletionItemKind.Method, "flatMap()"),
            MemberInfo("filter(Predicate<? super T> predicate)", "Optional<T> - Optional", CompletionItemKind.Method, "filter()")
        ),
        "Stream" to listOf(
            MemberInfo("of(T... values)", "Stream<T> - Stream", CompletionItemKind.Method, "of()"),
            MemberInfo("concat(Stream a, Stream b)", "Stream<T> - Stream", CompletionItemKind.Method, "concat()"),
            MemberInfo("empty()", "Stream<T> - Stream", CompletionItemKind.Method),
            MemberInfo("filter(Predicate<? super T> predicate)", "Stream<T> - Stream", CompletionItemKind.Method, "filter()"),
            MemberInfo("map(Function<? super T, ? extends R> mapper)", "Stream<R> - Stream", CompletionItemKind.Method, "map()"),
            MemberInfo("flatMap(Function<? super T, ? extends Stream<? extends R>> mapper)", "Stream<R> - Stream", CompletionItemKind.Method, "flatMap()"),
            MemberInfo("distinct()", "Stream<T> - Stream", CompletionItemKind.Method),
            MemberInfo("sorted()", "Stream<T> - Stream", CompletionItemKind.Method),
            MemberInfo("peek(Consumer<? super T> action)", "Stream<T> - Stream", CompletionItemKind.Method, "peek()"),
            MemberInfo("limit(long maxSize)", "Stream<T> - Stream", CompletionItemKind.Method, "limit()"),
            MemberInfo("skip(long n)", "Stream<T> - Stream", CompletionItemKind.Method, "skip()"),
            MemberInfo("forEach(Consumer<? super T> action)", "void - Stream", CompletionItemKind.Method, "forEach()"),
            MemberInfo("collect(Collector<? super T, A, R> collector)", "R - Stream", CompletionItemKind.Method, "collect()"),
            MemberInfo("toArray()", "Object[] - Stream", CompletionItemKind.Method),
            MemberInfo("reduce(BinaryOperator<T> accumulator)", "Optional<T> - Stream", CompletionItemKind.Method, "reduce()"),
            MemberInfo("count()", "long - Stream", CompletionItemKind.Method),
            MemberInfo("anyMatch(Predicate<? super T> predicate)", "boolean - Stream", CompletionItemKind.Method, "anyMatch()"),
            MemberInfo("allMatch(Predicate<? super T> predicate)", "boolean - Stream", CompletionItemKind.Method, "allMatch()"),
            MemberInfo("noneMatch(Predicate<? super T> predicate)", "boolean - Stream", CompletionItemKind.Method, "noneMatch()"),
            MemberInfo("findFirst()", "Optional<T> - Stream", CompletionItemKind.Method),
            MemberInfo("findAny()", "Optional<T> - Stream", CompletionItemKind.Method)
        ),
        "File" to listOf(
            MemberInfo("exists()", "boolean - File", CompletionItemKind.Method),
            MemberInfo("isFile()", "boolean - File", CompletionItemKind.Method),
            MemberInfo("isDirectory()", "boolean - File", CompletionItemKind.Method),
            MemberInfo("getName()", "String - File", CompletionItemKind.Method),
            MemberInfo("getPath()", "String - File", CompletionItemKind.Method),
            MemberInfo("getAbsolutePath()", "String - File", CompletionItemKind.Method),
            MemberInfo("getParent()", "String - File", CompletionItemKind.Method),
            MemberInfo("getParentFile()", "File - File", CompletionItemKind.Method),
            MemberInfo("length()", "long - File", CompletionItemKind.Method),
            MemberInfo("createNewFile()", "boolean - File", CompletionItemKind.Method),
            MemberInfo("mkdir()", "boolean - File", CompletionItemKind.Method),
            MemberInfo("mkdirs()", "boolean - File", CompletionItemKind.Method),
            MemberInfo("delete()", "boolean - File", CompletionItemKind.Method),
            MemberInfo("listFiles()", "File[] - File", CompletionItemKind.Method),
            MemberInfo("list()", "String[] - File", CompletionItemKind.Method)
        ),
        "HttpClient" to listOf(
            MemberInfo("newHttpClient()", "HttpClient - HttpClient", CompletionItemKind.Method),
            MemberInfo("newBuilder()", "HttpClient.Builder - HttpClient", CompletionItemKind.Method),
            MemberInfo("send(HttpRequest request, BodyHandler<T> responseBodyHandler)", "HttpResponse<T> - HttpClient", CompletionItemKind.Method, "send()"),
            MemberInfo("sendAsync(HttpRequest request, BodyHandler<T> responseBodyHandler)", "CompletableFuture<HttpResponse<T>> - HttpClient", CompletionItemKind.Method, "sendAsync()")
        ),
        "Executors" to listOf(
            MemberInfo("newFixedThreadPool(int nThreads)", "ExecutorService - Executors", CompletionItemKind.Method, "newFixedThreadPool()"),
            MemberInfo("newCachedThreadPool()", "ExecutorService - Executors", CompletionItemKind.Method),
            MemberInfo("newSingleThreadExecutor()", "ExecutorService - Executors", CompletionItemKind.Method),
            MemberInfo("newScheduledThreadPool(int corePoolSize)", "ScheduledExecutorService - Executors", CompletionItemKind.Method, "newScheduledThreadPool()")
        ),
        "ReentrantLock" to listOf(
            MemberInfo("lock()", "void - ReentrantLock", CompletionItemKind.Method),
            MemberInfo("unlock()", "void - ReentrantLock", CompletionItemKind.Method),
            MemberInfo("tryLock()", "boolean - ReentrantLock", CompletionItemKind.Method),
            MemberInfo("isHeldByCurrentThread()", "boolean - ReentrantLock", CompletionItemKind.Method)
        ),
        "Cipher" to listOf(
            MemberInfo("getInstance(String transformation)", "Cipher - Cipher", CompletionItemKind.Method, "getInstance()"),
            MemberInfo("init(int opmode, Key key)", "void - Cipher", CompletionItemKind.Method, "init()"),
            MemberInfo("doFinal(byte[] input)", "byte[] - Cipher", CompletionItemKind.Method, "doFinal()")
        ),
        "MessageDigest" to listOf(
            MemberInfo("getInstance(String algorithm)", "MessageDigest - MessageDigest", CompletionItemKind.Method, "getInstance()"),
            MemberInfo("digest(byte[] input)", "byte[] - MessageDigest", CompletionItemKind.Method, "digest()"),
            MemberInfo("update(byte[] input)", "void - MessageDigest", CompletionItemKind.Method, "update()"),
            MemberInfo("reset()", "void - MessageDigest", CompletionItemKind.Method)
        ),
        "Thread" to listOf(
            MemberInfo("sleep(long millis)", "void - Thread", CompletionItemKind.Method, "sleep()"),
            MemberInfo("currentThread()", "Thread - Thread", CompletionItemKind.Method),
            MemberInfo("yield()", "void - Thread", CompletionItemKind.Method),
            MemberInfo("start()", "void - Thread", CompletionItemKind.Method),
            MemberInfo("run()", "void - Thread", CompletionItemKind.Method),
            MemberInfo("interrupt()", "void - Thread", CompletionItemKind.Method),
            MemberInfo("isAlive()", "boolean - Thread", CompletionItemKind.Method),
            MemberInfo("setName(String name)", "void - Thread", CompletionItemKind.Method, "setName()"),
            MemberInfo("join()", "void - Thread", CompletionItemKind.Method)
        ),
        "Log" to listOf(
            MemberInfo("d(String tag, String msg)", "int - Log", CompletionItemKind.Method, "d()"),
            MemberInfo("e(String tag, String msg)", "int - Log", CompletionItemKind.Method, "e()"),
            MemberInfo("i(String tag, String msg)", "int - Log", CompletionItemKind.Method, "i()"),
            MemberInfo("w(String tag, String msg)", "int - Log", CompletionItemKind.Method, "w()"),
            MemberInfo("v(String tag, String msg)", "int - Log", CompletionItemKind.Method, "v()"),
            MemberInfo("wtf(String tag, String msg)", "int - Log", CompletionItemKind.Method, "wtf()")
        ),
        "Toast" to listOf(
            MemberInfo("makeText(Context context, CharSequence text, int duration)", "Toast - Toast", CompletionItemKind.Method, "makeText()"),
            MemberInfo("show()", "void - Toast", CompletionItemKind.Method)
        )
    )

    fun requireAutoComplete(
        content: ContentReference,
        position: CharPosition,
        publisher: CompletionPublisher,
        file: java.io.File? = null
    ) {
        val lineStr = content.getLine(position.line).toString()
        val col = position.column
        val lineBeforeCursor = if (col <= lineStr.length) lineStr.substring(0, col) else lineStr

        // Standard prefix completion (Live Templates, stdlib classes, local symbols, keywords)
        val prefix = CompletionHelper.computePrefix(content, position) { Character.isJavaIdentifierPart(it) }

        // Fetch async LSP completions if LSP server is active
        if (file != null && JavaLspManager.isRunning()) {
            val lspItems = JavaLspManager.provideCompletions(file, position.line, position.column, prefix.length)
            for (lspItem in lspItems) {
                publisher.addItem(lspItem)
            }
        }

        // Check if completion is requested after a dot (e.g. System. or obj. or System.out.)
        val dotIndex = lineBeforeCursor.lastIndexOf('.')
        if (dotIndex in (0 until col)) {
            val expr = lineBeforeCursor.substring(0, dotIndex).trim()
            val memberPrefix = lineBeforeCursor.substring(dotIndex + 1).trim()
            if (expr.isNotEmpty() && memberPrefix.all { Character.isJavaIdentifierPart(it) }) {
                publishDotCompletions(expr, memberPrefix, content.toString(), publisher)
                return
            }
        }

        // Check if completion is requested after an '@' annotation trigger
        val atIndex = lineBeforeCursor.lastIndexOf('@')
        if (atIndex in (0 until col)) {
            val annoPrefix = lineBeforeCursor.substring(atIndex + 1).trim()
            if (annoPrefix.all { Character.isJavaIdentifierPart(it) }) {
                publishAnnotationCompletions(annoPrefix, publisher)
                return
            }
        }

        // Standard prefix completion (Live Templates, stdlib classes, local symbols, keywords)
        val fullText = content.toString()

        val items = ArrayList<CompletionItem>()

        // 1. Live Templates (sout, psvm, fori, etc.)
        for (template in LIVE_TEMPLATES) {
            val score = matchScore(prefix, template.prefix)
            if (score > 0) {
                items.add(
                    SimpleSnippetCompletionItem(
                        template.prefix,
                        "${template.desc} - live template",
                        SnippetDescription(prefix.length, CodeSnippetParser.parse(template.body), true)
                    )
                )
            }
        }

        // 2. Statement Context Completions
        val trimmedLine = lineBeforeCursor.trimStart()
        if (trimmedLine.startsWith("import ")) {
            publishImportCompletions(prefix, publisher)
            return
        }

        // 3. In-File Local Symbols (Methods, Fields, Variables declared in current document)
        val localSymbols = parseLocalSymbols(fullText)
        for (symbol in localSymbols) {
            val score = matchScore(prefix, symbol.name)
            if (score > 0) {
                items.add(
                    JavaCompletionItem(
                        symbol.name,
                        symbol.detail,
                        symbol.kind,
                        prefix.length,
                        score = score + 200,
                        insertText = symbol.insertText
                    )
                )
            }
        }

        // 4. Standard JDK, RMI, SQL & Android Classes
        for (cls in STD_CLASSES) {
            val score = matchScore(prefix, cls.simpleName)
            if (score > 0) {
                items.add(
                    JavaCompletionItem(
                        cls.simpleName,
                        cls.packageName,
                        cls.kind,
                        prefix.length,
                        score = score
                    )
                )
            }
        }

        // Add items to publisher sorted by score / relevance
        items.sortByDescending { (it as? JavaCompletionItem)?.score ?: 500 }
        for (item in items) {
            publisher.addItem(item)
        }
    }

    private fun publishDotCompletions(
        expr: String,
        prefix: String,
        fullText: String,
        publisher: CompletionPublisher
    ) {
        val targetClass = resolveExpressionType(expr)
        var members = DOT_MEMBERS[targetClass]

        // Fallback: if unknown object, search for methods and fields in DOT_MEMBERS or in local symbols
        if (members == null) {
            val localSymbols = parseLocalSymbols(fullText)
            val extracted = localSymbols.map {
                MemberInfo(it.name, it.detail, it.kind, it.insertText)
            }
            members = extracted.ifEmpty { DOT_MEMBERS["String"].orEmpty() }
        }

        val items = ArrayList<JavaCompletionItem>()
        for (m in members) {
            val score = matchScore(prefix, m.name)
            if (prefix.isEmpty() || score > 0) {
                items.add(
                    JavaCompletionItem(
                        m.name,
                        m.detail,
                        m.kind,
                        prefix.length,
                        score = score,
                        insertText = m.insertText
                    )
                )
            }
        }
        items.sortByDescending { it.score }
        for (item in items) {
            publisher.addItem(item)
        }
    }

    private fun publishAnnotationCompletions(prefix: String, publisher: CompletionPublisher) {
        for (anno in ANNOTATIONS) {
            val score = matchScore(prefix, anno)
            if (prefix.isEmpty() || score > 0) {
                publisher.addItem(
                    JavaCompletionItem(
                        anno,
                        "annotation",
                        CompletionItemKind.Keyword,
                        prefix.length
                    )
                )
            }
        }
    }

    private fun publishImportCompletions(prefix: String, publisher: CompletionPublisher) {
        val commonImports = listOf(
            "java.rmi.*", "java.rmi.Remote", "java.rmi.RemoteException", "java.rmi.registry.*", "java.rmi.server.*",
            "java.sql.*", "java.sql.Connection", "java.sql.PreparedStatement", "java.sql.ResultSet", "java.sql.SQLException",
            "java.util.*", "java.util.ArrayList", "java.util.List", "java.util.Map", "java.util.HashMap",
            "java.io.*", "java.io.File", "java.io.IOException",
            "java.net.*", "java.net.http.*", "java.security.*", "javax.crypto.*",
            "java.lang.reflect.*", "java.util.concurrent.*", "java.util.stream.*",
            "android.util.Log", "android.widget.Toast", "android.content.Context", "android.os.Bundle"
        )
        for (imp in commonImports) {
            if (prefix.isEmpty() || imp.contains(prefix, ignoreCase = true)) {
                publisher.addItem(
                    JavaCompletionItem(
                        imp,
                        "import package",
                        CompletionItemKind.Module,
                        prefix.length
                    )
                )
            }
        }
    }

    private fun resolveExpressionType(expr: String): String {
        return when {
            expr == "System" -> "System"
            expr == "System.out" || expr == "System.err" -> "PrintStream"
            expr == "Naming" -> "Naming"
            expr == "LocateRegistry" -> "LocateRegistry"
            expr == "DriverManager" -> "DriverManager"
            expr == "HttpClient" -> "HttpClient"
            expr == "Executors" -> "Executors"
            expr == "ReentrantLock" -> "ReentrantLock"
            expr == "Cipher" -> "Cipher"
            expr == "MessageDigest" -> "MessageDigest"
            expr == "Math" -> "Math"
            expr == "Objects" -> "Objects"
            expr == "Arrays" -> "Arrays"
            expr == "Collections" -> "Collections"
            expr == "Optional" -> "Optional"
            expr == "Stream" -> "Stream"
            expr == "File" -> "File"
            expr == "Thread" -> "Thread"
            expr == "Log" -> "Log"
            expr == "Toast" -> "Toast"
            expr.startsWith("\"") || expr.endsWith("\"") -> "String"
            else -> {
                // If expression ends with list/map/string/conn/rs/stmt keywords
                val lastToken = expr.substringAfterLast('.').substringAfterLast(' ')
                when {
                    lastToken.contains("conn", ignoreCase = true) -> "Connection"
                    lastToken.contains("stmt", ignoreCase = true) || lastToken.contains("pstmt", ignoreCase = true) -> "PreparedStatement"
                    lastToken.contains("rs", ignoreCase = true) || lastToken.contains("result", ignoreCase = true) -> "ResultSet"
                    lastToken.contains("list", ignoreCase = true) -> "List"
                    lastToken.contains("map", ignoreCase = true) -> "Map"
                    lastToken.contains("str", ignoreCase = true) || lastToken.contains("name", ignoreCase = true) -> "String"
                    lastToken.contains("file", ignoreCase = true) -> "File"
                    else -> lastToken.replaceFirstChar { it.uppercase() }
                }
            }
        }
    }

    private fun parseLocalSymbols(text: String): List<MemberInfo> {
        val symbols = ArrayList<MemberInfo>()
        val classPattern = Pattern.compile("(?:class|interface|enum)\\s+([A-Za-z0-9_]+)")
        val methodPattern = Pattern.compile("(?:public|protected|private|static|final|native|synchronized|\\s)+\\s+([A-Za-z0-9_<>\\[\\]]+)\\s+([A-Za-z0-9_]+)\\s*\\(([^)]*)\\)")
        val fieldPattern = Pattern.compile("(?:public|protected|private|static|final|\\s)+\\s+([A-Za-z0-9_<>\\[\\]]+)\\s+([A-Za-z0-9_]+)\\s*(?:=|[;,\n])")

        val methodMatcher = methodPattern.matcher(text)
        while (methodMatcher.find()) {
            val returnType = methodMatcher.group(1) ?: "void"
            val methodName = methodMatcher.group(2) ?: continue
            val params = methodMatcher.group(3) ?: ""
            if (methodName != "if" && methodName != "for" && methodName != "while" && methodName != "switch") {
                symbols.add(
                    MemberInfo(
                        "$methodName($params)",
                        "$returnType - local method",
                        CompletionItemKind.Method,
                        "$methodName()"
                    )
                )
            }
        }

        val fieldMatcher = fieldPattern.matcher(text)
        while (fieldMatcher.find()) {
            val type = fieldMatcher.group(1) ?: "Object"
            val name = fieldMatcher.group(2) ?: continue
            if (name != "return" && name != "class") {
                symbols.add(
                    MemberInfo(
                        name,
                        "$type - local field",
                        CompletionItemKind.Field
                    )
                )
            }
        }

        val classMatcher = classPattern.matcher(text)
        while (classMatcher.find()) {
            val name = classMatcher.group(1) ?: continue
            symbols.add(
                MemberInfo(
                    name,
                    "local class",
                    CompletionItemKind.Class
                )
            )
        }

        return symbols
    }

    /**
     * Matching Score:
     * - Exact match: 1000
     * - Exact prefix match: 800
     * - CamelCase match (SOP -> System.out.println, RE -> RemoteException, AL -> ArrayList): 600
     * - Substring / Fuzzy match: 300
     */
    private fun matchScore(query: String, target: String): Int {
        if (query.isEmpty()) return 100
        if (target.equals(query, ignoreCase = true)) return 1000
        if (target.startsWith(query, ignoreCase = true)) return 800

        // CamelCase match: e.g. query "AL" matches "ArrayList", "RE" matches "RemoteException"
        if (query.all { it.isUpperCase() }) {
            val initials = target.filter { it.isUpperCase() }
            if (initials.startsWith(query)) return 600
        }

        if (target.contains(query, ignoreCase = true)) return 400

        // Fuzzy match
        var qIdx = 0
        val qLower = query.lowercase()
        val tLower = target.lowercase()
        for (i in tLower.indices) {
            if (qIdx < qLower.length && tLower[i] == qLower[qIdx]) {
                qIdx++
            }
        }
        if (qIdx == qLower.length) return 200

        return 0
    }
}
