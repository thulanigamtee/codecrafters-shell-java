import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;
import java.util.Scanner;
import java.util.Set;

public class Main {

    private static Set<String> builtinCommands = Set.of("echo", "type", "exit", "pwd", "cd");

    private static Path currentDir = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();

    public static void main(String[] args) throws Exception {

        try (Scanner scanner = new Scanner(System.in)) {
            while (true) {
                System.out.print("$ ");

                String[] commands = scanner.nextLine().split(" ");
                if (commands[0].equals("exit")) {
                    break;
                } else if (commands[0].equals("echo")) {
                    System.out.println(String.join(" ", Arrays.copyOfRange(commands, 1, commands.length)));
                    continue;
                } else if (commands[0].equals("type")) {
                    type(commands[1]);
                    continue;
                } else if(commands[0].equals("pwd")) {
                  pwd();
                  continue;
                } else if(commands[0].equals("cd")) {
                  if(commands.length < 2) {
                    System.out.println("cd: missing operand");
                  } else cd(commands[1]);
                  continue;
                }

                Optional<String> executablePath = findExecutableInPath(commands[0]);
                if (executablePath.isPresent()) {
                    Process process = new ProcessBuilder(commands).inheritIO().start();
                    process.waitFor();
                    continue;
                }

                System.out.println(commands[0] + ": command not found");
            }
        }
    }

    public static void pwd() {
      System.out.println(System.getProperty("user.dir"));
    }

    
    public static void cd(String target) {
        Path targetPath = Path.of(target);

        if (!targetPath.isAbsolute()) {
            System.out.println("cd: " + target + ": No such file or directory");
            return;
        }

        if (!Files.exists(targetPath) || !Files.isDirectory(targetPath)) {
            System.out.println("cd: " + target + ": No such file or directory");
            return;
        }

        currentDir = targetPath.toAbsolutePath().normalize();
    }


    public static Optional<String> findExecutableInPath(String command) {
        String envPath = System.getenv("PATH");

        for (String dirName : envPath.split(File.pathSeparator)) {
            Path filePath = Path.of(dirName, command);
            if (Files.exists(filePath) && Files.isExecutable(filePath)) {
                return Optional.of(filePath.toAbsolutePath().toString());
            }
        }

        return Optional.empty();
    }

    public static void type(String command) {
        if (builtinCommands.contains(command)) {
            System.out.println(command + " is a shell builtin");
            return;
        }

        Optional<String> executablePath = findExecutableInPath(command);
        if (executablePath.isPresent()) {
            System.out.println(command + " is " + executablePath.get());
            return;
        }

        System.out.println(command + ": not found");
    }
}
