package pers.roinflam.carianstyle.scan;

import pers.roinflam.carianstyle.platform.Services;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemNotFoundException;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

// NeoForge / Forge 运行期有加载器扫好的注解表，Fabric 没有，所以两边都在构建时用 ASM 扫编译输出写成清单，两个平台发现的类和先后才一样。
// 格式变了要改 HEADER 的版本号，旧代码读新格式直接报错；按类名排序是格式的一部分，登记顺序就是清单顺序，读的时候也核。
// 防过期清单：Gradle 生成前先清空输出目录；IDE 自己编译时输出里没有清单，直接报找不到；开发环境第一次读时再重扫比对一遍。
// 清单缺失、为空、格式不对都抛异常：少登记一个附魔，存档里带它的物品就会丢附魔，宁可开不起来。
public final class ScanIndex {

    public static final String HEADER = "# carianstyle scan index v1";
    public static final String DIR = "META-INF/carianstyle/";
    public static final String ENCHANTMENTS = "enchantments.list";
    public static final String SUBSCRIBERS = "subscribers.list";

    private static final Pattern BINARY_NAME = Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)*");

    public record Subscriber(SubscriberSide side, String className) {
        public Subscriber {
            Objects.requireNonNull(side, "side");
            Objects.requireNonNull(className, "className");
        }
    }

    private static List<String> enchantments;
    private static List<Subscriber> subscribers;
    private static boolean devChecked;

    private ScanIndex() {
    }

    public static synchronized List<String> enchantmentClasses() {
        if (enchantments == null) {
            List<String> parsed = parseEnchantments(ENCHANTMENTS, readResource(ENCHANTMENTS));
            // 自检通过才缓存：调用方吞掉异常再来取，也拿不到没核过的清单
            checkFreshInDevelopment();
            enchantments = parsed;
        }
        return enchantments;
    }

    public static synchronized List<Subscriber> subscribers() {
        if (subscribers == null) {
            List<Subscriber> parsed = parseSubscribers(SUBSCRIBERS, readResource(SUBSCRIBERS));
            checkFreshInDevelopment();
            subscribers = parsed;
        }
        return subscribers;
    }

    private static List<String> readResource(String name) {
        // 用类相对的绝对路径。NeoForge 上模组在命名模块里，会先在本模组里找；Fabric 上是整个类路径里第一个，
        // 靠目录名 META-INF/carianstyle/ 只有本模组用来避免撞名
        InputStream found = ScanIndex.class.getResourceAsStream("/" + DIR + name);
        if (found == null) {
            // 1.20.1 开发环境里 common 是单独一个模块，清单在平台模块的资源里，按类相对找不到，再问类加载器
            found = ScanIndex.class.getClassLoader().getResourceAsStream(DIR + name);
        }
        try (InputStream in = found) {
            if (in == null) {
                throw new IllegalStateException("找不到类清单 " + DIR + name + "：构建没有生成，或者打包漏了");
            }
            return readLines(in);
        } catch (IOException e) {
            throw new IllegalStateException("读类清单 " + DIR + name + " 出错", e);
        }
    }

    static List<String> readLines(InputStream in) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line);
            }
        }
        return lines;
    }

    static List<String> parseEnchantments(String source, List<String> lines) {
        List<String> body = body(source, lines);
        List<String> names = new ArrayList<>(body.size());
        for (int i = 0; i < body.size(); i++) {
            names.add(checkName(source, i + 2, body.get(i)));
        }
        checkSorted(source, names);
        return Collections.unmodifiableList(names);
    }

    static List<Subscriber> parseSubscribers(String source, List<String> lines) {
        List<String> body = body(source, lines);
        List<Subscriber> result = new ArrayList<>(body.size());
        List<String> names = new ArrayList<>(body.size());
        for (int i = 0; i < body.size(); i++) {
            int lineNo = i + 2;
            String line = body.get(i);
            int tab = line.indexOf('\t');
            if (tab < 0 || line.indexOf('\t', tab + 1) >= 0) {
                throw bad(source, lineNo, "应为「端<TAB>类名」", line);
            }
            SubscriberSide side;
            try {
                side = SubscriberSide.valueOf(line.substring(0, tab));
            } catch (IllegalArgumentException e) {
                throw bad(source, lineNo, "端只能是 BOTH 或 CLIENT", line);
            }
            String name = checkName(source, lineNo, line.substring(tab + 1));
            result.add(new Subscriber(side, name));
            names.add(name);
        }
        checkSorted(source, names);
        return Collections.unmodifiableList(result);
    }

    private static List<String> body(String source, List<String> lines) {
        if (lines.isEmpty()) {
            throw new IllegalStateException("类清单 " + source + " 是空文件");
        }
        if (!HEADER.equals(stripCr(lines.get(0)))) {
            throw bad(source, 1, "首行应为「" + HEADER + "」", lines.get(0));
        }
        if (lines.size() == 1) {
            throw new IllegalStateException("类清单 " + source + " 只有首行、一个类都没有");
        }
        List<String> body = new ArrayList<>(lines.size() - 1);
        for (int i = 1; i < lines.size(); i++) {
            String line = stripCr(lines.get(i));
            if (line.isEmpty()) {
                throw bad(source, i + 1, "不许有空行", line);
            }
            body.add(line);
        }
        return body;
    }

    private static String checkName(String source, int lineNo, String name) {
        if (!BINARY_NAME.matcher(name).matches()) {
            throw bad(source, lineNo, "不是合法的类名", name);
        }
        return name;
    }

    private static void checkSorted(String source, List<String> names) {
        for (int i = 1; i < names.size(); i++) {
            int c = names.get(i - 1).compareTo(names.get(i));
            if (c >= 0) {
                throw bad(source, i + 2, c == 0 ? "类名重复" : "没有按类名排序", names.get(i));
            }
        }
    }

    private static String stripCr(String line) {
        // 被人在 Windows 上手改过、换行变成 CRLF 时照样认
        return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
    }

    private static IllegalStateException bad(String source, int lineNo, String why, String line) {
        return new IllegalStateException("类清单 " + source + " 第 " + lineNo + " 行" + why + "：「" + line + "」");
    }

    static String renderEnchantments(List<String> classNames) {
        StringBuilder sb = new StringBuilder(HEADER).append('\n');
        classNames.stream().distinct().sorted().forEach(n -> sb.append(n).append('\n'));
        return sb.toString();
    }

    static String renderSubscribers(List<Subscriber> entries) {
        StringBuilder sb = new StringBuilder(HEADER).append('\n');
        entries.stream()
                .sorted((a, b) -> a.className().compareTo(b.className()))
                .forEach(s -> sb.append(s.side().name()).append('\t').append(s.className()).append('\n'));
        return sb.toString();
    }

    private static void checkFreshInDevelopment() {
        if (devChecked || !Services.platform().isDevelopment()) {
            return;
        }
        // 两个文件都按原始行比，不经解析：一个清单本来就该是空的时候（还没有订阅类），不妨碍核另一个。
        // 通过了才记下，没通过的下次再取还会再核、再抛
        List<String> enchantmentLines = readResource(ENCHANTMENTS);
        List<String> subscriberLines = readResource(SUBSCRIBERS);
        verifyFreshLines(developmentRoots(enchantmentLines, subscriberLines), enchantmentLines, subscriberLines);
        devChecked = true;
    }

    // 收清单里各个类所在的根是兜底：开发环境的类路径把类拆到别处时，只扫本类的根会把整份清单判成多出来的。
    // 找不到类文件的跳过，重扫时自然会报出来。
    private static List<Path> developmentRoots(List<String> enchantmentLines, List<String> subscriberLines) {
        Set<Path> roots = new LinkedHashSet<>();
        roots.add(locateRoot(ScanIndex.class));
        List<String> names = new ArrayList<>();
        for (String line : enchantmentLines) {
            names.add(stripCr(line));
        }
        for (String line : subscriberLines) {
            String s = stripCr(line);
            names.add(s.substring(s.indexOf('\t') + 1));
        }
        ClassLoader loader = ScanIndex.class.getClassLoader();
        for (String name : names) {
            if (name.isEmpty() || name.startsWith("#")) {
                continue;
            }
            String entry = name.replace('.', '/') + ".class";
            URL url = loader.getResource(entry);
            if (url != null) {
                roots.add(rootOf(entry, url));
            }
        }
        return new ArrayList<>(roots);
    }

    static void verifyFresh(Path root, List<String> enchantments, List<Subscriber> subscribers) {
        verifyFreshLines(root, renderEnchantments(enchantments).lines().toList(),
                renderSubscribers(subscribers).lines().toList());
    }

    static void verifyFreshLines(Path root, List<String> enchantmentLines, List<String> subscriberLines) {
        verifyFreshLines(List.of(root), enchantmentLines, subscriberLines);
    }

    static void verifyFreshLines(List<Path> roots, List<String> enchantmentLines, List<String> subscriberLines) {
        ScanIndexScanner.Result actual;
        String where = roots.stream().map(p -> p.toUri().toString()).collect(Collectors.joining("、"));
        try {
            actual = ScanIndexScanner.scan(roots);
        } catch (IOException e) {
            throw new IllegalStateException("开发环境重扫模组目录 " + where + " 出错", e);
        }
        List<String> problems = new ArrayList<>();
        diff(problems, ENCHANTMENTS, enchantmentLines, renderEnchantments(actual.enchantments()).lines().toList());
        diff(problems, SUBSCRIBERS, subscriberLines, renderSubscribers(actual.subscribers()).lines().toList());
        if (!problems.isEmpty()) {
            throw new IllegalStateException("类清单过期（和 " + where + " 下的类对不上），重新经 Gradle 构建：\n  "
                    + String.join("\n  ", problems));
        }
    }

    private static void diff(List<String> out, String name, List<String> fileLines, List<String> expected) {
        List<String> listed = fileLines.stream().map(ScanIndex::stripCr).toList();
        if (listed.equals(expected)) {
            return;
        }
        int before = out.size();
        for (String s : expected) {
            if (!listed.contains(s)) {
                out.add(name + " 少了：" + s);
            }
        }
        for (String s : listed) {
            if (!expected.contains(s)) {
                out.add(name + " 多了：" + s);
            }
        }
        if (out.size() == before) {
            out.add(name + " 内容相同但顺序或重复行不对");
        }
    }

    // 开发环境里是编译输出目录；NeoForge 上是类和资源目录合起来的那个虚拟根
    static Path locateRoot(Class<?> anchor) {
        String entry = anchor.getName().replace('.', '/') + ".class";
        URL url = anchor.getResource("/" + entry);
        if (url == null) {
            throw new IllegalStateException("开发环境自检找不到 " + entry + " 所在位置");
        }
        return rootOf(entry, url);
    }

    private static Path rootOf(String entry, URL url) {
        Path classFile;
        try {
            URI uri = url.toURI();
            try {
                classFile = Path.of(uri);
            } catch (FileSystemNotFoundException e) {
                // jar: 这类要先开文件系统；开发环境一般是目录，走不到这里。开出来的不关：返回的路径要用它，
                // 而且只在开发环境开一次
                classFile = FileSystems.newFileSystem(uri, Map.of()).provider().getPath(uri);
            }
        } catch (URISyntaxException | IOException | RuntimeException e) {
            throw new IllegalStateException("开发环境自检认不出 " + url + " 这种位置", e);
        }
        Path root = classFile;
        for (int i = entry.split("/").length; i > 0; i--) {
            root = root.getParent();
            if (root == null) {
                throw new IllegalStateException("开发环境自检从 " + classFile + " 倒推不出模组根目录");
            }
        }
        return root;
    }

    static synchronized void resetForTest() {
        enchantments = null;
        subscribers = null;
        devChecked = false;
    }
}
