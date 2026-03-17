import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Scanner;
import java.util.Set;

public class Main {
  public static void main(String[] args) throws Exception {
    Scanner scanner = new Scanner(System.in);
    String cwd = System.getProperty("user.dir");
    Set<String> builtins = new HashSet<>(Arrays.asList(new String[] { "exit", "echo", "type", "pwd", "cd" }));

    String PATH = System.getenv("PATH");
    Map<String, String> commands = new HashMap<String, String>();
    for (String dir : PATH.split(":")) {
      File dirFile = new File(dir);
      File[] children = dirFile.listFiles();
      if (children == null)
        continue;
      for (File file : dirFile.listFiles()) {
        if (Files.isExecutable(file.toPath()))
          commands.put(file.getName(), file.getAbsolutePath());
      }
    }

    while (true) {
      System.out.print("$ ");
      String input = scanner.nextLine();
      String[] words = input.split(" ");
      String cmd = words[0];
      if (cmd.equals("exit"))
        System.exit(0);
      else if (cmd.equals("echo"))
        System.out.println(input.substring(5));
      else if (cmd.equals("pwd"))
        System.out.println(cwd);
      else if (cmd.equals("cd")) {
        String target;

        if (words.length < 2) {
          target = "~";
        } else {
          target = words[1];
        }

        String home = System.getenv("HOME");

        File dir;

        if (target.equals("~")) {
          dir = new File(home);
        } else if (target.startsWith("~/")) {
          dir = new File(home, target.substring(2));
        } else {
          File raw = new File(target);

          if (raw.isAbsolute()) {
            dir = raw;
          } else {
            dir = new File(cwd, target);
          }
        }

        File canonicalDir = dir.getCanonicalFile();

        if (canonicalDir.exists() && canonicalDir.isDirectory()) {
          cwd = canonicalDir.getAbsolutePath();
        } else {
          System.out.println("cd: " + target + ": No such file or directory");
        }

      } else if (cmd.equals("type")) {
        String subcmd = words[1];
        if (builtins.contains(subcmd))
          System.out.println(subcmd + " is a shell builtin");
        else if (commands.containsKey(subcmd))
          System.out.println(subcmd + " is " + commands.get(subcmd));
        else
          System.out.println(subcmd + ": not found");
      } else if (commands.containsKey(cmd)) {
        ProcessBuilder processBuilder = new ProcessBuilder(words);
        Process process = processBuilder.start();
        BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
        String line;
        while ((line = reader.readLine()) != null) {
          System.out.println(line);
        }
      } else {
        System.out.println(input + ": command not found");
      }
    }
  }
}
