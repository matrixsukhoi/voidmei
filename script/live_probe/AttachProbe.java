import com.sun.tools.attach.VirtualMachine;

/** 通过 JDK8 Attach API 把 LiveProbe agent 挂到运行中的 VoidMei JVM；参数：pid agentJar 输出文件。 */
public class AttachProbe {
    public static void main(String[] args) throws Exception {
        VirtualMachine vm = VirtualMachine.attach(args[0]);
        try {
            vm.loadAgent(args[1], args[2]);
        } finally {
            vm.detach();
        }
    }
}
