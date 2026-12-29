package br.com.terralix.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.TerraliX;
import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.constantpool.FieldRefEntry;
import java.lang.classfile.constantpool.InterfaceMethodRefEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * O código é compilado com a API do Spigot. Um método que no Paper tem outro nome, outros parâmetros ou
 * outro retorno só falharia quando alguém o usasse, então aqui todos são procurados na API do Paper.
 */
class PaperLinkTest {

    private static final List<String> APIS = List.of("org/bukkit/", "org/spigotmc/", "net/md_5/", "net/kyori/", "com/mojang/");

    @Test
    void tudoOQueOCodigoUsaTambemExisteNoPaper() throws IOException, URISyntaxException {
        Path classes = Path.of(TerraliX.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        TreeSet<String> missing = new TreeSet<>();
        int[] checked = {0};
        try (Stream<Path> files = Files.walk(classes)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".class")).toList()) {
                for (PoolEntry entry : ClassFile.of().parse(file).constantPool()) {
                    if (entry instanceof MemberRefEntry member
                            && APIS.stream().anyMatch(member.owner().asInternalName()::startsWith)) {
                        checked[0]++;
                        if (!exists(member)) {
                            missing.add(member.owner().asInternalName() + "." + member.name() + member.type());
                        }
                    }
                }
            }
        }
        assertTrue(checked[0] > 1000, "Só " + checked[0]);
        assertEquals(new TreeSet<>(), missing);
    }

    private static boolean exists(MemberRefEntry member) {
        try {
            Class<?> type = Class.forName(member.owner().asInternalName().replace('/', '.'), false,
                    PaperLinkTest.class.getClassLoader());
            // Uma classe que na outra API é interface também não serve.
            return (member instanceof FieldRefEntry || type.isInterface() == member instanceof InterfaceMethodRefEntry)
                    && exists(type, member);
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    private static boolean exists(Class<?> type, MemberRefEntry member) {
        String name = member.name().stringValue();
        String descriptor = member.type().stringValue();
        boolean here = member instanceof FieldRefEntry
                ? Arrays.stream(type.getDeclaredFields()).filter(field -> field.getName().equals(name))
                        .map(Field::getType).anyMatch(field -> field.descriptorString().equals(descriptor))
                : name.equals("<init>")
                        ? Arrays.stream(type.getDeclaredConstructors()).anyMatch(constructor -> descriptor.equals(
                                MethodType.methodType(void.class, constructor.getParameterTypes())
                                        .descriptorString()))
                        : Arrays.stream(type.getDeclaredMethods()).filter(method -> method.getName().equals(name))
                                .anyMatch(method -> descriptor.equals(descriptor(method)));
        return here || type.getSuperclass() != null && exists(type.getSuperclass(), member)
                || type.isInterface() && Arrays.stream(Object.class.getMethods())
                        .anyMatch(method -> method.getName().equals(name) && descriptor.equals(descriptor(method)))
                || Arrays.stream(type.getInterfaces()).anyMatch(parent -> exists(parent, member));
    }

    private static String descriptor(Method method) {
        return MethodType.methodType(method.getReturnType(), method.getParameterTypes()).descriptorString();
    }
}
