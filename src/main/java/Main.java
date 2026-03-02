import java.io.File;
import java.util.Scanner;
import java.util.regex.Pattern;
import java.util.List;
import java.util.ArrayList;

public class Main {
  public static void main(String[] args) throws Exception {

    String[] builtInCommands = { "exit", "echo", "type" };

    Scanner scanner = new Scanner(System.in);

    while (true) {
      System.out.print("$ ");

      String input = scanner.nextLine();

      String[] parts = input.split(" ", 2);
      String command = parts[0];
      String argument = "";

      if (parts.length > 1)
        argument = parts[1];

      if (command.equals("exit"))
        break;

      if (command.equals("echo")) {
        System.out.println(argument);

      } else if (command.equals("type")) {

        boolean found = false;

        for (String builtIn : builtInCommands) {
          if (argument.equals(builtIn)) {
            System.out.println(argument + " is a shell builtin");
            found = true;
            break;
          }
        }

        if (found)
          continue;

        String pathEnv = System.getenv("PATH");
        if (pathEnv != null && !pathEnv.isEmpty()) {
          String[] dirs = pathEnv.split(Pattern.quote(File.pathSeparator));
          for (String dir : dirs) {
            if (dir.isEmpty())
              dir = ".";
            File candidate = new File(dir, argument);

            if (candidate.exists() && candidate.isFile() && candidate.canExecute()) {
              System.out.println(argument + " is " + candidate.getAbsolutePath());
              found = true;
              break;
            }
          }
        }

        if (!found)
          System.out.println(argument + ": not found");

      } else {
        File executable = null;

        String pathEnv = System.getenv("PATH");
        if (pathEnv != null && pathEnv.isEmpty()) {
          String[] dirs = pathEnv.split(Pattern.quote(File.pathSeparator));
          for (String dir : dirs) {
            if (dir.isEmpty())
              dir = ".";
            File candidate = new File(dir, command);

            if (candidate.exists() && candidate.isFile() && candidate.canExecute()) {
              executable = candidate;
              break;
            }

          }
        }

        if (executable == null) {
          System.out.println(command + ": command not found");
          continue;
        }

        List<String> cmd = new ArrayList<>();
        cmd.add(executable.getAbsolutePath());

        cmd.add("sh");
        cmd.add("-c");
        cmd.add("exec \"$0\" \"$@\"");
        cmd.add(command);

        if (!argument.isEmpty()) {
          String[] argsParts = argument.split(" ");
          for (String a : argsParts) {
            if (!a.isEmpty())
              cmd.add(a);
          }
        }

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.inheritIO();
        Process p = pb.start();
        p.waitFor();

      }

    }

    scanner.close();
  }
}
