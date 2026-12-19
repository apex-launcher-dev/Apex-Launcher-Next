package com.russoviller.cryogenic.client.bridge;

import com.russoviller.cryogenic.client.api.At;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.AdviceAdapter;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.List;

/**
 * Injects the hook calls into the game classes when they load (or are re-transformed).
 *
 * <p>HEAD: builds the argument array, calls {@link Dispatcher#head} and, if the callback
 * cancelled, returns its value. RETURN: before each return, passes the value through
 * {@link Dispatcher#ret}. No new local variables: everything stays on the operand stack, and the
 * only new branch (HEAD) gets an explicit frame with the method parameters, so the class is
 * written without recomputing frames (no class loading inside the transformer).</p>
 */
final class HookTransformer implements ClassFileTransformer {

    @Override
    public byte[] transform(ClassLoader loader, String className, Class<?> redefined, ProtectionDomain pd, byte[] bytes) {
        if (className == null || bytes == null) return null;
        try {
            if (skip(className)) return null;
            Bridge.onClassSeen(className, loader, bytes);
            List<Bridge.Target> targets = Bridge.targetsFor(className);
            if (targets == null || targets.isEmpty()) return null;
            return inject(bytes, targets);
        } catch (Throwable t) {
            Bridge.log("Transform of " + className + " failed: " + t);
            return null;
        }
    }

    private static boolean skip(String n) {
        return n.startsWith("java/") || n.startsWith("javax/") || n.startsWith("jdk/") || n.startsWith("sun/")
            || n.startsWith("com/sun/") || n.startsWith("com/russoviller/cryogenic/client/");
    }

    static byte[] inject(byte[] bytes, final List<Bridge.Target> targets) {
        ClassReader reader = new ClassReader(bytes);
        final int[] changed = {0};
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        final String owner = reader.getClassName();
        ClassVisitor cv = new ClassVisitor(Opcodes.ASM9, writer) {
            int version;

            @Override
            public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
                this.version = version;
                super.visit(version, access, name, signature, superName, interfaces);
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                MethodVisitor mv = super.visitMethod(access, name, desc, signature, exceptions);
                if ((access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) return mv;
                List<HookSpec> head = null;
                List<HookSpec> ret = null;
                for (Bridge.Target t : targets) {
                    if (!t.runtimeName.equals(name)) continue;
                    if (t.runtimeDesc != null && !t.runtimeDesc.equals(desc)) continue;
                    if (t.spec.at == At.HEAD) {
                        if (head == null) head = new ArrayList<HookSpec>(2);
                        head.add(t.spec);
                    } else {
                        if (ret == null) ret = new ArrayList<HookSpec>(2);
                        ret.add(t.spec);
                    }
                    t.spec.applied = true;
                }
                if (head == null && ret == null) return mv;
                changed[0]++;
                return new Injector(mv, access, name, desc, owner, version, head, ret);
            }
        };
        reader.accept(cv, ClassReader.EXPAND_FRAMES);
        if (changed[0] == 0) return null;
        return writer.toByteArray();
    }

    private static final class Injector extends AdviceAdapter {
        private final String owner;
        private final String methodName;
        private final int classVersion;
        private final List<HookSpec> head;
        private final List<HookSpec> ret;
        private final boolean isStatic;
        private final boolean isCtor;
        private final Type returnType;
        private final Type[] argTypes;
        /** RETURN: this e os argumentos guardados na entrada (o ProGuard marca como mortos no fim). */
        private int selfLocal = -1;
        private int argsLocal = -1;

        Injector(MethodVisitor mv, int access, String name, String desc, String owner, int version,
                 List<HookSpec> head, List<HookSpec> ret) {
            super(Opcodes.ASM9, mv, access, name, desc);
            this.owner = owner;
            this.methodName = name;
            this.classVersion = version & 0xFFFF;
            this.head = head;
            this.ret = ret;
            this.isStatic = (access & Opcodes.ACC_STATIC) != 0;
            this.isCtor = "<init>".equals(name);
            this.returnType = Type.getReturnType(desc);
            this.argTypes = Type.getArgumentTypes(desc);
        }

        private void pushSelf() {
            if (isStatic) visitInsn(Opcodes.ACONST_NULL);
            else visitVarInsn(Opcodes.ALOAD, 0);
        }

        @Override
        protected void onMethodEnter() {
            if (ret != null) {
                //guarda this e os argumentos em variáveis novas ANTES do código do HEAD (os frames
                //depois daqui já incluem as variáveis novas com o tipo certo)
                if (!isStatic) {
                    visitVarInsn(Opcodes.ALOAD, 0);
                    selfLocal = newLocal(Type.getObjectType(owner));
                    storeLocal(selfLocal);
                }
                loadArgArray();
                argsLocal = newLocal(Type.getType(Object[].class));
                storeLocal(argsLocal);
            }
            if (head == null) return;
            //um array de argumentos para todos os HEAD: o que o callback trocar (setArg) volta
            //para os parâmetros antes do código do método
            loadArgArray();
            final int headArgs = newLocal(Type.getType(Object[].class));
            storeLocal(headArgs);
            for (HookSpec spec : head) {
                pushDispatcher();
                //payload {0, id, self, args, method, null, sort}
                push(7);
                visitTypeInsn(Opcodes.ANEWARRAY, "java/lang/Object");
                store(0, () -> boxInt(0));
                store(1, () -> boxInt(spec.id));
                store(2, this::pushSelf);
                store(3, () -> loadLocal(headArgs));
                store(4, () -> visitLdcInsn(methodName));
                store(6, () -> visitLdcInsn(sortOf()));
                callApply();
                for (int i = 0; i < argTypes.length; i++) {
                    loadLocal(headArgs);
                    push(i);
                    visitInsn(Opcodes.AALOAD);
                    unbox(argTypes[i]);
                    storeArg(i);
                }
                if (isCtor) {
                    //construtor não pode ser interrompido depois do super()
                    visitInsn(Opcodes.POP);
                    continue;
                }
                Label go = new Label();
                visitInsn(Opcodes.DUP);
                visitJumpInsn(Opcodes.IFNULL, go);
                //cancelado: Object[]{valor}
                visitTypeInsn(Opcodes.CHECKCAST, "[Ljava/lang/Object;");
                visitInsn(Opcodes.ICONST_0);
                visitInsn(Opcodes.AALOAD);
                unboxTo();
                visitInsn(returnType.getOpcode(Opcodes.IRETURN));
                visitLabel(go);
                if (classVersion >= Opcodes.V1_6) {
                    Object[] locals = entryLocals();
                    super.visitFrame(Opcodes.F_NEW, locals.length, locals, 1, new Object[]{"java/lang/Object"});
                }
                visitInsn(Opcodes.POP);
            }
        }

        private void pushDispatcher() {
            visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/System", "getProperties", "()Ljava/util/Properties;", false);
            visitLdcInsn(Dispatcher.PROPERTY);
            visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/util/Properties", "get", "(Ljava/lang/Object;)Ljava/lang/Object;", false);
            visitTypeInsn(Opcodes.CHECKCAST, "java/util/function/Function");
        }

        private void callApply() {
            visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/function/Function", "apply", "(Ljava/lang/Object;)Ljava/lang/Object;", true);
        }

        /** Stack: [.., array] -> array[index] = value; keeps [.., array]. */
        private void store(int index, Runnable value) {
            visitInsn(Opcodes.DUP);
            push(index);
            value.run();
            visitInsn(Opcodes.AASTORE);
        }

        private void boxInt(int v) {
            push(v);
            visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;", false);
        }

        private String sortOf() {
            switch (returnType.getSort()) {
                case Type.VOID: return "V";
                case Type.OBJECT: case Type.ARRAY: return "L";
                default: return returnType.getDescriptor();
            }
        }

        /** Locals at the method start: this + parameters (expanded frame form). */
        private Object[] entryLocals() {
            List<Object> l = new ArrayList<Object>(argTypes.length + 1);
            if (!isStatic) l.add(owner);
            for (Type t : argTypes) {
                switch (t.getSort()) {
                    case Type.BOOLEAN: case Type.BYTE: case Type.CHAR: case Type.SHORT: case Type.INT:
                        l.add(Opcodes.INTEGER); break;
                    case Type.FLOAT: l.add(Opcodes.FLOAT); break;
                    case Type.LONG: l.add(Opcodes.LONG); break;
                    case Type.DOUBLE: l.add(Opcodes.DOUBLE); break;
                    case Type.ARRAY: l.add(t.getDescriptor()); break;
                    default: l.add(t.getInternalName());
                }
            }
            return l.toArray();
        }

        /** Stack: [Object] -> the method return type (JDK unboxing only). */
        private void unboxTo() {
            switch (returnType.getSort()) {
                case Type.VOID:
                    visitInsn(Opcodes.POP);
                    return;
                case Type.BOOLEAN:
                    visitTypeInsn(Opcodes.CHECKCAST, "java/lang/Boolean");
                    visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/Boolean", "booleanValue", "()Z", false);
                    return;
                case Type.CHAR:
                    visitTypeInsn(Opcodes.CHECKCAST, "java/lang/Character");
                    visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/Character", "charValue", "()C", false);
                    return;
                case Type.BYTE: number("byteValue", "()B"); return;
                case Type.SHORT: number("shortValue", "()S"); return;
                case Type.INT: number("intValue", "()I"); return;
                case Type.LONG: number("longValue", "()J"); return;
                case Type.FLOAT: number("floatValue", "()F"); return;
                case Type.DOUBLE: number("doubleValue", "()D"); return;
                default:
                    visitTypeInsn(Opcodes.CHECKCAST, returnType.getSort() == Type.ARRAY ? returnType.getDescriptor() : returnType.getInternalName());
            }
        }

        private void number(String name, String desc) {
            visitTypeInsn(Opcodes.CHECKCAST, "java/lang/Number");
            visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/Number", name, desc, false);
        }

        @Override
        protected void onMethodExit(int opcode) {
            if (ret == null || opcode == Opcodes.ATHROW) return;
            for (HookSpec spec : ret) {
                //[valor] -> Object (void: null)
                if (returnType.getSort() == Type.VOID) visitInsn(Opcodes.ACONST_NULL);
                else box(returnType);
                //[valor, fn] -> [fn, valor] -> [fn, valor, arr] -> [fn, arr, valor, arr] -> [fn, arr, arr, valor]
                pushDispatcher();
                visitInsn(Opcodes.SWAP);
                push(7);
                visitTypeInsn(Opcodes.ANEWARRAY, "java/lang/Object");
                visitInsn(Opcodes.DUP_X1);
                visitInsn(Opcodes.SWAP);
                //[fn, arr, arr, valor] -> arr[5] = valor
                push(5);
                visitInsn(Opcodes.SWAP);
                visitInsn(Opcodes.AASTORE);
                store(0, () -> boxInt(1));
                store(1, () -> boxInt(spec.id));
                store(2, () -> {
                    if (selfLocal >= 0) loadLocal(selfLocal);
                    else visitInsn(Opcodes.ACONST_NULL);
                });
                store(3, () -> loadLocal(argsLocal));
                store(4, () -> visitLdcInsn(methodName));
                store(6, () -> visitLdcInsn(sortOf()));
                callApply();
                unboxTo();
            }
        }
    }
}
