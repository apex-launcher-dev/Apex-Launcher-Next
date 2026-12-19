package com.russoviller.cryogenic.client.bridge;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Mojang names -> names of the running game.
 *
 * <p>Sources: Mojang client mappings (named -> official, ProGuard format), Fabric intermediary
 * (official -> intermediary, tiny v1/v2) and MCPConfig (official -> SRG, tsrg v1/v2). With
 * "named" (26.1+, NeoForge, Forge 1.20.6+) nothing is loaded: names are already Mojang names.</p>
 *
 * <p>All class names here are internal names (with '/').</p>
 */
final class Mappings {
    enum Ns { NAMED, INTERMEDIARY, OFFICIAL, SRG }

    static final class MethodEntry {
        final String namedDesc;
        final String runtimeName;
        final String runtimeDesc;

        MethodEntry(String namedDesc, String runtimeName, String runtimeDesc) {
            this.namedDesc = namedDesc;
            this.runtimeName = runtimeName;
            this.runtimeDesc = runtimeDesc;
        }
    }

    static final class ClassEntry {
        final String named;
        String runtime;
        final Map<String, String> fields = new HashMap<String, String>(8);
        /** Mojang name -> runtime type descriptor (nomes iguais com tipos diferentes no ofuscado). */
        final Map<String, String> fieldDescs = new HashMap<String, String>(8);
        final Map<String, List<MethodEntry>> methods = new HashMap<String, List<MethodEntry>>(8);

        ClassEntry(String named) {
            this.named = named;
        }
    }

    final Ns ns;
    private final Map<String, ClassEntry> byNamed;
    private final Map<String, ClassEntry> byRuntime;

    private Mappings(Ns ns, Map<String, ClassEntry> byNamed) {
        this.ns = ns;
        this.byNamed = byNamed;
        this.byRuntime = new HashMap<String, ClassEntry>(byNamed.size() * 2);
        for (ClassEntry e : byNamed.values()) byRuntime.put(e.runtime, e);
    }

    static Mappings named() {
        return new Mappings(Ns.NAMED, Collections.<String, ClassEntry>emptyMap());
    }

    boolean isIdentity() {
        return ns == Ns.NAMED;
    }

    /** Runtime internal name of a Mojang class (the same name when unknown). */
    String classToRuntime(String named) {
        ClassEntry e = byNamed.get(named);
        return e == null ? named : e.runtime;
    }

    /** Mojang name of a runtime class, or null when it is not a mapped game class. */
    String classToNamed(String runtime) {
        if (isIdentity()) return runtime;
        ClassEntry e = byRuntime.get(runtime);
        return e == null ? null : e.named;
    }

    ClassEntry entryByNamed(String named) {
        return byNamed.get(named);
    }

    ClassEntry entryByRuntime(String runtime) {
        return byRuntime.get(runtime);
    }

    /** Runtime name of a field declared in the Mojang class owner (the same name when unknown). */
    String fieldToRuntime(String namedOwner, String name) {
        ClassEntry e = byNamed.get(namedOwner);
        if (e == null) return name;
        String r = e.fields.get(name);
        return r == null ? name : r;
    }

    /** Runtime type descriptor of a field, or null when unknown. */
    String fieldDesc(String namedOwner, String name) {
        ClassEntry e = byNamed.get(namedOwner);
        return e == null ? null : e.fieldDescs.get(name);
    }

    /** Runtime (name, desc) of the methods with this Mojang name; desc filter in Mojang names or null. */
    List<MethodEntry> methodsToRuntime(String namedOwner, String name, String namedDesc) {
        ClassEntry e = byNamed.get(namedOwner);
        if (e == null || isIdentity()) {
            List<MethodEntry> one = new ArrayList<MethodEntry>(1);
            one.add(new MethodEntry(namedDesc, name, namedDesc == null ? null : descToRuntime(namedDesc)));
            return one;
        }
        List<MethodEntry> all = e.methods.get(name);
        List<MethodEntry> out = new ArrayList<MethodEntry>();
        if (all == null) {
            //métodos que não estão no mapeamento (toString, equals, construtores sem nome...): mesmo nome
            out.add(new MethodEntry(namedDesc, name, namedDesc == null ? null : descToRuntime(namedDesc)));
            return out;
        }
        for (MethodEntry m : all) if (namedDesc == null || namedDesc.equals(m.namedDesc)) out.add(m);
        return out;
    }

    /** Converts a descriptor written with Mojang names to the runtime names. */
    String descToRuntime(String desc) {
        if (isIdentity() || desc == null) return desc;
        StringBuilder sb = new StringBuilder(desc.length() + 16);
        int i = 0;
        while (i < desc.length()) {
            char c = desc.charAt(i);
            if (c == 'L') {
                int end = desc.indexOf(';', i);
                String cls = desc.substring(i + 1, end);
                sb.append('L').append(classToRuntime(cls)).append(';');
                i = end + 1;
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }

    int classCount() {
        return byNamed.size();
    }

    // ------------------------------------------------------------------ loading

    /**
     * @param mojang      Mojang client mappings (ProGuard txt), required for OFFICIAL/INTERMEDIARY/SRG
     * @param second      official -> intermediary (tiny) or official -> srg (tsrg) lines, or null
     */
    static Mappings load(Ns ns, File mojang, List<String> second) throws Exception {
        if (ns == Ns.NAMED) return named();
        if (mojang == null || !mojang.isFile()) throw new IllegalStateException("Mojang mappings missing");
        Map<String, ClassEntry> byNamed = new HashMap<String, ClassEntry>(16384);
        //named -> official de classes primeiro (os descritores precisam dele)
        Map<String, String> namedToOff = new HashMap<String, String>(16384);
        List<String[]> rawMembers = new ArrayList<String[]>(200000);
        BufferedReader in = new BufferedReader(new InputStreamReader(new java.io.FileInputStream(mojang), StandardCharsets.UTF_8), 1 << 16);
        try {
            String line;
            String currentNamed = null;
            while ((line = in.readLine()) != null) {
                if (line.isEmpty() || line.charAt(0) == '#') continue;
                if (line.charAt(0) != ' ') {
                    //"net.minecraft.client.Minecraft -> fgo:"
                    int arrow = line.indexOf(" -> ");
                    if (arrow < 0 || !line.endsWith(":")) { currentNamed = null; continue; }
                    currentNamed = line.substring(0, arrow).replace('.', '/');
                    String off = line.substring(arrow + 4, line.length() - 1).replace('.', '/');
                    namedToOff.put(currentNamed, off);
                    continue;
                }
                if (currentNamed == null) continue;
                String t = line.trim();
                if (t.isEmpty() || t.charAt(0) == '#') continue;
                rawMembers.add(new String[]{currentNamed, t});
            }
        } finally {
            in.close();
        }
        Map<String, String> offToNamed = new HashMap<String, String>(namedToOff.size() * 2);
        for (Map.Entry<String, String> e : namedToOff.entrySet()) offToNamed.put(e.getValue(), e.getKey());

        //segunda tabela: official -> runtime
        Map<String, String> offClass = new HashMap<String, String>(16384);
        Map<String, String> offField = new HashMap<String, String>(131072);   // "owner name" -> runtime
        Map<String, String> offMethod = new HashMap<String, String>(262144);  // "owner name desc" -> runtime
        if (ns == Ns.INTERMEDIARY) parseTiny(second, offClass, offField, offMethod);
        else if (ns == Ns.SRG) parseTsrg(second, offClass, offField, offMethod);

        for (Map.Entry<String, String> e : namedToOff.entrySet()) {
            ClassEntry ce = new ClassEntry(e.getKey());
            String off = e.getValue();
            switch (ns) {
                case OFFICIAL: ce.runtime = off; break;
                case INTERMEDIARY: { String r = offClass.get(off); ce.runtime = r != null ? r : off; break; }
                default: ce.runtime = e.getKey(); //SRG: classes com nome Mojang (Forge 1.17+)
            }
            byNamed.put(ce.named, ce);
        }
        Mappings m = new Mappings(ns, byNamed);

        for (String[] rm : rawMembers) {
            String owner = rm[0];
            String t = rm[1];
            ClassEntry ce = byNamed.get(owner);
            if (ce == null) continue;
            String offOwner = namedToOff.get(owner);
            int arrow = t.lastIndexOf(" -> ");
            if (arrow < 0) continue;
            String offName = t.substring(arrow + 4).trim();
            String left = t.substring(0, arrow);
            int paren = left.indexOf('(');
            if (paren < 0) {
                //campo: "type name"
                int sp = left.lastIndexOf(' ');
                if (sp < 0) continue;
                String name = left.substring(sp + 1);
                String namedType = javaToDesc(left.substring(0, sp).trim());
                String runtime;
                switch (ns) {
                    case OFFICIAL: runtime = offName; break;
                    default: {
                        String r = offField.get(offOwner + " " + offName);
                        runtime = r != null ? r : offName;
                    }
                }
                ce.fields.put(name, runtime);
                switch (ns) {
                    case OFFICIAL: ce.fieldDescs.put(name, mapDesc(namedType, namedToOff)); break;
                    case INTERMEDIARY: ce.fieldDescs.put(name, mapDesc(mapDesc(namedType, namedToOff), offClass)); break;
                    default: ce.fieldDescs.put(name, namedType);
                }
            } else {
                //método: "[a:b:]ret name(args)[:c:d]"
                String head = left;
                //números de linha no começo
                int colon;
                while ((colon = head.indexOf(':')) >= 0 && colon < paren && isDigits(head, 0, colon)) {
                    head = head.substring(colon + 1);
                    paren = head.indexOf('(');
                }
                int close = head.indexOf(')', paren);
                if (close < 0) continue;
                String sig = head.substring(0, close + 1);
                int sp = sig.lastIndexOf(' ', paren);
                if (sp < 0) continue;
                String ret = sig.substring(0, sp).trim();
                String name = sig.substring(sp + 1, paren);
                String args = sig.substring(paren + 1, close);
                StringBuilder nd = new StringBuilder("(");
                if (!args.isEmpty()) for (String a : args.split(",")) nd.append(javaToDesc(a.trim()));
                nd.append(')').append(javaToDesc(ret));
                String namedDesc = nd.toString();
                String offDesc = mapDesc(namedDesc, namedToOff);
                String runtimeName;
                String runtimeDesc;
                switch (ns) {
                    case OFFICIAL:
                        runtimeName = offName;
                        runtimeDesc = offDesc;
                        break;
                    case INTERMEDIARY: {
                        String r = offMethod.get(offOwner + " " + offName + " " + offDesc);
                        runtimeName = r != null ? r : offName;
                        runtimeDesc = mapDesc(offDesc, offClass);
                        break;
                    }
                    default: {
                        String r = offMethod.get(offOwner + " " + offName + " " + offDesc);
                        runtimeName = r != null ? r : offName;
                        runtimeDesc = namedDesc;
                    }
                }
                List<MethodEntry> list = ce.methods.get(name);
                if (list == null) { list = new ArrayList<MethodEntry>(2); ce.methods.put(name, list); }
                list.add(new MethodEntry(namedDesc, runtimeName, runtimeDesc));
            }
        }
        return m;
    }

    private static boolean isDigits(String s, int from, int to) {
        if (to <= from) return false;
        for (int i = from; i < to; i++) if (!Character.isDigit(s.charAt(i))) return false;
        return true;
    }

    private static String mapDesc(String desc, Map<String, String> classes) {
        StringBuilder sb = new StringBuilder(desc.length() + 8);
        int i = 0;
        while (i < desc.length()) {
            char c = desc.charAt(i);
            if (c == 'L') {
                int end = desc.indexOf(';', i);
                String cls = desc.substring(i + 1, end);
                String r = classes.get(cls);
                sb.append('L').append(r != null ? r : cls).append(';');
                i = end + 1;
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }

    static String javaToDesc(String type) {
        int dims = 0;
        while (type.endsWith("[]")) {
            dims++;
            type = type.substring(0, type.length() - 2);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < dims; i++) sb.append('[');
        if ("int".equals(type)) sb.append('I');
        else if ("long".equals(type)) sb.append('J');
        else if ("float".equals(type)) sb.append('F');
        else if ("double".equals(type)) sb.append('D');
        else if ("boolean".equals(type)) sb.append('Z');
        else if ("byte".equals(type)) sb.append('B');
        else if ("char".equals(type)) sb.append('C');
        else if ("short".equals(type)) sb.append('S');
        else if ("void".equals(type)) sb.append('V');
        else sb.append('L').append(type.replace('.', '/')).append(';');
        return sb.toString();
    }

    /** Tiny v1 ("v1\tofficial\tintermediary") or v2 ("tiny\t2\t0\tofficial\tintermediary"). */
    private static void parseTiny(List<String> lines, Map<String, String> cls, Map<String, String> fld, Map<String, String> mth) {
        if (lines == null || lines.isEmpty()) throw new IllegalStateException("intermediary mappings missing");
        String header = lines.get(0);
        if (header.startsWith("v1")) {
            for (int i = 1; i < lines.size(); i++) {
                String[] p = lines.get(i).split("\t");
                if (p.length < 3) continue;
                if ("CLASS".equals(p[0])) cls.put(p[1], p[2]);
                else if ("FIELD".equals(p[0]) && p.length >= 5) fld.put(p[1] + " " + p[3], p[4]);
                else if ("METHOD".equals(p[0]) && p.length >= 5) mth.put(p[1] + " " + p[3] + " " + p[2], p[4]);
            }
        } else {
            String owner = null;
            for (int i = 1; i < lines.size(); i++) {
                String l = lines.get(i);
                if (l.isEmpty()) continue;
                int depth = 0;
                while (depth < l.length() && l.charAt(depth) == '\t') depth++;
                String[] p = l.substring(depth).split("\t");
                if (depth == 0 && "c".equals(p[0]) && p.length >= 3) {
                    owner = p[1];
                    cls.put(p[1], p[2]);
                } else if (depth == 1 && owner != null && p.length >= 4) {
                    if ("f".equals(p[0])) fld.put(owner + " " + p[2], p[3]);
                    else if ("m".equals(p[0])) mth.put(owner + " " + p[2] + " " + p[1], p[3]);
                }
            }
        }
    }

    /** tsrg2 ("tsrg2 obf srg id") or tsrg v1. Official -> SRG. */
    private static void parseTsrg(List<String> lines, Map<String, String> cls, Map<String, String> fld, Map<String, String> mth) {
        if (lines == null || lines.isEmpty()) throw new IllegalStateException("SRG mappings missing");
        boolean v2 = lines.get(0).startsWith("tsrg2");
        String owner = null;
        for (int i = v2 ? 1 : 0; i < lines.size(); i++) {
            String l = lines.get(i);
            if (l.isEmpty()) continue;
            int depth = 0;
            while (depth < l.length() && l.charAt(depth) == '\t') depth++;
            if (depth >= 2) continue; //"static" e parâmetros
            String[] p = l.substring(depth).split(" ");
            if (depth == 0) {
                if (p.length >= 2) { owner = p[0]; cls.put(p[0], p[1]); }
            } else if (owner != null) {
                if (p.length >= 3 && p[1].startsWith("(")) mth.put(owner + " " + p[0] + " " + p[1], p[2]);
                else if (p.length >= 2 && !p[1].startsWith("(")) fld.put(owner + " " + p[0], p[1]);
            }
        }
    }

    static List<String> readLines(InputStream in) throws Exception {
        List<String> out = new ArrayList<String>(200000);
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16);
        try {
            String l;
            while ((l = r.readLine()) != null) out.add(l);
        } finally {
            r.close();
        }
        return out;
    }

    /** "mappings/mappings.tiny" from an intermediary jar, or a plain .tiny file. */
    static List<String> readTiny(File file) throws Exception {
        if (file.getName().endsWith(".tiny")) return readLines(new java.io.FileInputStream(file));
        ZipFile zip = new ZipFile(file);
        try {
            ZipEntry e = zip.getEntry("mappings/mappings.tiny");
            if (e == null) throw new IllegalStateException("no mappings.tiny in " + file);
            return readLines(zip.getInputStream(e));
        } finally {
            zip.close();
        }
    }

    /** config/joined.tsrg from an MCPConfig zip, or a plain .tsrg file. */
    static List<String> readTsrg(File file) throws Exception {
        if (file.getName().endsWith(".tsrg")) return readLines(new java.io.FileInputStream(file));
        ZipFile zip = new ZipFile(file);
        try {
            ZipEntry e = zip.getEntry("config/joined.tsrg");
            if (e == null) throw new IllegalStateException("no joined.tsrg in " + file);
            return readLines(zip.getInputStream(e));
        } finally {
            zip.close();
        }
    }
}
