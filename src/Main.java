import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.nio.file.Files;
import java.nio.file.Paths;

public class Main {
	private static final String ARTICLES_DIR_PATH = "../checker/input/articles/";
	private static final String AUX_FILES_DIR_PATH = "../checker/input/files/";

	public static final ObjectMapper mapper = new ObjectMapper();

	public static void main(String[] args) {
		int numberOfThreads = Integer.parseInt(args[0]);
		String articlesListPath = args[1];
		String auxListPath = args[2];

		List<File> inputFiles = new ArrayList<>();
		Set<String> categories = new HashSet<>();
		Set<String> languages = new HashSet<>();
		Set<String> linkingWords = new HashSet<>();

		try (Scanner scanner = new Scanner(new File(articlesListPath))) {
			if (scanner.hasNextInt()) {
				int n = scanner.nextInt();
				if (scanner.hasNextLine()) scanner.nextLine();

				for (int i = 0; i < n; i++) {
					if (scanner.hasNextLine()) {
						String rawLine = scanner.nextLine().trim();
						if (!rawLine.isEmpty()) {
							String filename = getFileName(rawLine);
							inputFiles.add(new File(ARTICLES_DIR_PATH + filename));
						}
					}
				}
			}
		} catch (IOException e) {
			System.err.println(e.getMessage());
			return;
		}

		try (Scanner scanner = new Scanner(new File(auxListPath))) {
			if (scanner.hasNextInt()) {
				int n = scanner.nextInt();
				if (scanner.hasNextLine()) scanner.nextLine();

				for (int i = 0; i < n; i++) {
					if (scanner.hasNextLine()) {
						String rawLine = scanner.nextLine().trim();
						if (!rawLine.isEmpty()) {
							String filename = getFileName(rawLine);
							String fullPath = AUX_FILES_DIR_PATH + filename;

							if (filename.contains("languages")) {
								languages = readSetFromFile(fullPath);
							} else if (filename.contains("categories")) {
								categories = readSetFromFile(fullPath);
							} else if (filename.contains("linking_words")) {
								linkingWords = readSetFromFile(fullPath);
							}
						}
					}
				}
			}
		} catch (IOException e) {
			System.err.println(e.getMessage());
			return;
		}

		ThreadContext context = new ThreadContext(
				numberOfThreads,
				inputFiles,
				categories,
				languages,
				linkingWords
		);

		List<Thread> threads = new ArrayList<>();
		for (int i = 0; i < numberOfThreads; i++) {
			Worker worker = new Worker(i, context);
			Thread t = new Thread(worker);
			t.start();
			threads.add(t);
		}

		for (Thread t : threads) {
			try {
				t.join();
			} catch (InterruptedException e) {
				e.printStackTrace();
			}
		}
	}

	private static String getFileName(String path) {
		int lastSlash = path.lastIndexOf('/');
		return (lastSlash >= 0) ? path.substring(lastSlash + 1) : path;
	}

	private static Set<String> readSetFromFile(String filePath) {
		Set<String> set = new HashSet<>();
		try {
			List<String> lines = Files.readAllLines(Paths.get(filePath));
			for (String line : lines) {
				if (!line.trim().isEmpty()) {
					set.add(line.trim());
				}
			}
		} catch (IOException e) {
			System.err.println(e.getMessage());
		}
		return set;
	}
}
