import java.io.*;
import java.nio.file.Files;
import java.util.*;

public class Main {

    private static String[] tokenize(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean inSingle = false;
        boolean inDouble = false;
        boolean escaping = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (escaping) {
                if (inSingle) {
                    current.append(c);
                } else if (inDouble) {
                    if (c == '"' || c == '\\' || c == '$')
                        current.append(c);
                    else
                        current.append('\\').append(c);
                } else {
                    current.append(c);
                }
                escaping = false;
                continue;
            }

            if (c == '\\' && !inSingle) {
                escaping = true;
                continue;
            }

            if (!inSingle && !inDouble) {

                if (c == '1' && i + 1 < input.length() && input.charAt(i + 1) == '>') {
                    if (current.length() > 0) {
                        tokens.add(current.toString());
                        current.setLength(0);
                    }
                    tokens.add("1>");
                    i++;
                    continue;
                }

                if (c == '>') {
                    if (current.length() > 0) {
                        tokens.add(current.toString());
                        current.setLength(0);
                    }
                    tokens.add(">");
                    continue;
                }
            }

            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
                continue;
            }
            if (c == '"' && !inSingle) {
                inDouble = !inDouble;
                continue;
            }

            if (Character.isWhitespace(c) && !inSingle && !inDouble) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }

        if (escaping) current.append('\\');
        if (current.length() > 0) tokens.add(current.toString());

        return tokens.toArray(new String[0]);
    }

    private static void writeOutputToFile(String path, String text) throws IOException {
        FileWriter fw = new FileWriter(path, false);    // overwrite
        fw.write(text);
        fw.close();
    }

    public static void main(String[] args) throws Exception {

        Scanner scanner = new Scanner(System.in);
        String cwd = System.getProperty("user.dir");

        Set<String> builtins = new HashSet<>(Arrays.asList("exit", "echo", "pwd", "cd", "type"));

        Map<String, String> commands = new HashMap<>();
        String PATH = System.getenv("PATH");
        for (String d : PATH.split(":")) {
            File dir = new File(d);
            File[] files = dir.listFiles();
            if (files == null) continue;

            for (File f : files) {
                if (Files.isExecutable(f.toPath())) {
                    commands.put(f.getName(), f.getAbsolutePath());
                }
            }
        }

        while (true) {

            System.out.print("$ ");
            String input = scanner.nextLine();

            if (input.trim().isEmpty())
                continue;

            String[] tokens = tokenize(input);
            if (tokens.length == 0) continue;

            String stdoutFile = null;
            List<String> cmdWords = new ArrayList<>();

            for (int i = 0; i < tokens.length; i++) {
                String t = tokens[i];

                if (t.equals(">") || t.equals("1>")) {
                    stdoutFile = tokens[i + 1];
                    i++;
                } else {
                    cmdWords.add(t);
                }
            }

            tokens = cmdWords.toArray(new String[0]);
            if (tokens.length == 0) continue;

            String cmd = tokens[0];


            if (cmd.equals("exit")) System.exit(0);

            else if (cmd.equals("echo")) {
                StringBuilder out = new StringBuilder();
                for (int i = 1; i < tokens.length; i++) {
                    out.append(tokens[i]);
                    if (i < tokens.length - 1) out.append(" ");
                }
                out.append("\n");

                if (stdoutFile == null)
                    System.out.print(out.toString());
                else
                    writeOutputToFile(stdoutFile, out.toString());
            }

            else if (cmd.equals("pwd")) {
                String out = cwd + "\n";

                if (stdoutFile == null) System.out.print(out);
                else writeOutputToFile(stdoutFile, out);
            }

            else if (cmd.equals("cd")) {
                String target = tokens.length < 2 ? "~" : tokens[1];
                String home = System.getenv("HOME");
                File dir;

                if (target.equals("~")) dir = new File(home);
                else if (target.startsWith("~/")) dir = new File(home, target.substring(2));
                else {
                    File raw = new File(target);
                    dir = raw.isAbsolute() ? raw : new File(cwd, target);
                }

                File canon = dir.getCanonicalFile();
                if (canon.exists() && canon.isDirectory())
                    cwd = canon.getAbsolutePath();
                else
                    System.out.println("cd: " + target + ": No such file or directory");
            }

            else if (cmd.equals("type")) {
                String name = tokens[1];
                String out;

                if (builtins.contains(name))
                    out = name + " is a shell builtin\n";
                else if (commands.containsKey(name))
                    out = name + " is " + commands.get(name) + "\n";
                else
                    out = name + ": not found\n";

                if (stdoutFile == null) System.out.print(out);
                else writeOutputToFile(stdoutFile, out);
            }

            else if (commands.containsKey(cmd)) {

                ProcessBuilder pb = new ProcessBuilder(tokens);
                pb.directory(new File(cwd));

                if (stdoutFile != null) {
                    pb.redirectOutput(new File(stdoutFile));
                }

                pb.redirectError(ProcessBuilder.Redirect.INHERIT);

                Process p = pb.start();

                if (stdoutFile == null) {
                    InputStream is = p.getInputStream();
                    int b;
                    while ((b = is.read()) != -1) {
                        System.out.write(b);
                    }
                }

                p.waitFor();
            }

            else {
                System.out.println(cmd + ": command not found");
            }
        }
    }
}
