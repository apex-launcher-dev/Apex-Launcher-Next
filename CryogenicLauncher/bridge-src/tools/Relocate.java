import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.SimpleRemapper;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/**
 * Builds CryoBridge.jar: the bridge classes + ASM, with ASM moved to
 * com/russoviller/cryogenic/shaded/asm so it never clashes with the ASM of Fabric/Forge.
 * Usage: Relocate <out.jar> <in.jar>...
 */
public class Relocate {
    static final String FROM = "org/objectweb/asm/";
    static final String TO = "com/russoviller/cryogenic/shaded/asm/";

    public static void main(String[] args) throws Exception {
        Manifest mf = new Manifest();
        Attributes a = mf.getMainAttributes();
        a.put(Attributes.Name.MANIFEST_VERSION, "1.0");
        a.putValue("Premain-Class", "com.russoviller.cryogenic.client.bridge.CryoBridgeAgent");
        a.putValue("Agent-Class", "com.russoviller.cryogenic.client.bridge.CryoBridgeAgent");
        a.putValue("Can-Retransform-Classes", "true");
        a.putValue("Can-Redefine-Classes", "true");
        a.putValue("Implementation-Title", "Cryogenic Launcher client bridge");
        SimpleRemapper remapper = new SimpleRemapper(new java.util.HashMap<String, String>()) {
            @Override public String map(String key) {
                //só nomes de classe (chaves de método/campo vêm como "dono.nome")
                if (key.indexOf('.') >= 0) return null;
                return key.startsWith(FROM) ? TO + key.substring(FROM.length()) : null;
            }
        };
        Set<String> written = new HashSet<String>();
        try (JarOutputStream out = new JarOutputStream(new FileOutputStream(args[0]), mf)) {
            written.add("META-INF/MANIFEST.MF");
            for (int i = 1; i < args.length; i++) {
                try (JarFile jar = new JarFile(args[i])) {
                    Enumeration<JarEntry> en = jar.entries();
                    while (en.hasMoreElements()) {
                        JarEntry e = en.nextElement();
                        String name = e.getName();
                        if (e.isDirectory() || name.startsWith("META-INF/") || name.endsWith("module-info.class")) continue;
                        byte[] data;
                        try (InputStream in = jar.getInputStream(e)) { data = in.readAllBytes(); }
                        if (name.endsWith(".class")) {
                            ClassReader r = new ClassReader(data);
                            ClassWriter w = new ClassWriter(0);
                            r.accept(new ClassRemapper(w, remapper), 0);
                            data = w.toByteArray();
                            if (name.startsWith(FROM)) name = TO + name.substring(FROM.length());
                        }
                        if (!written.add(name)) continue;
                        JarEntry ne = new JarEntry(name);
                        ne.setTime(315532800000L);
                        out.putNextEntry(ne);
                        out.write(data);
                        out.closeEntry();
                    }
                }
            }
        }
    }
}
