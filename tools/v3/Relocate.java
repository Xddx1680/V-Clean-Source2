import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.*;

public class Relocate {
    static final String OLD = "com/thegwchr/fuzzy/";
    static final String NEW = "com/thegwchr/v3/";
    static final String KEEP = "com/thegwchr/fuzzy/CleanLanguage";
    static final Set<String> SEEDS = Set.of("CleanArchive", "CleanDlcList", "CleanGameText", "CleanImportLog", "CleanImportPlan",
        "CleanModFiles", "CleanOiv", "CleanPcArchive", "CleanRpfIndex", "CleanRpfJobs", "CleanRpfOrder", "CleanRpfPatch", "CleanRpfRead", "CleanRpfWriter");

    static String top(String n) { int i = n.indexOf('$'); return i < 0 ? n : n.substring(0, i); }

    public static void main(String[] args) throws Exception {
        Map<String, byte[]> all = new TreeMap<>();
        try (ZipFile z = new ZipFile(args[0])) {
            for (ZipEntry e : Collections.list(z.entries())) {
                String n = e.getName();
                if (n.endsWith(".class")) all.put(n.substring(0, n.length() - 6), z.getInputStream(e).readAllBytes());
            }
        }
        Set<String> closure = new TreeSet<>();
        Deque<String> todo = new ArrayDeque<>();
        for (String c : all.keySet()) {
            String t = top(c);
            if (t.startsWith(OLD) && SEEDS.contains(t.substring(OLD.length()))) { closure.add(c); todo.add(c); }
        }
        Map<String, String> external = new TreeMap<>();
        List<String> problems = new ArrayList<>();
        while (!todo.isEmpty()) {
            String c = todo.pop();
            Set<String> refs = new HashSet<>();
            Remapper record = new Remapper() {
                @Override public String map(String n) { refs.add(n); return n; }
            };
            ClassReader reader = new ClassReader(all.get(c));
            reader.accept(new ClassRemapper(new ClassWriter(0), record), 0);
            reader.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                    if ((access & Opcodes.ACC_NATIVE) != 0) problems.add("NATIVE " + c + "." + name + desc);
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override public void visitLdcInsn(Object v) {
                            if (v instanceof String && (((String) v).contains("com.thegwchr") || ((String) v).contains("com/thegwchr")))
                                System.out.println("STRING " + c + "." + name + " " + v);
                        }
                    };
                }
            }, 0);
            for (String r : refs) {
                if (all.containsKey(r) && !top(r).equals(KEEP)) {
                    if (closure.add(r)) todo.add(r);
                } else if (!r.matches("(java|javax|android|dalvik|org/json|org/xml|org/w3c|org/xmlpull)/.*")) {
                    external.putIfAbsent(r, c);
                }
            }
        }
        external.forEach((k, v) -> System.out.println("EXTERNAL " + k + " <- " + v));
        problems.forEach(System.out::println);
        Remapper move = new Remapper() {
            @Override public String map(String n) { return closure.contains(n) && n.startsWith(OLD) ? NEW + n.substring(OLD.length()) : n; }
        };
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(args[1]))) {
            for (String c : closure) {
                ClassWriter w = new ClassWriter(0);
                new ClassReader(all.get(c)).accept(new ClassRemapper(w, move), 0);
                ZipEntry e = new ZipEntry(move.map(c) + ".class");
                e.setTime(315532800000L);
                out.putNextEntry(e);
                out.write(w.toByteArray());
                out.closeEntry();
            }
        }
        System.out.println("CLOSURE " + closure.size() + " PROBLEMS " + problems.size());
    }
}
