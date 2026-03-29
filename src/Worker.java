import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

public class Worker implements Runnable {
	int id;
	private final ThreadContext ctx;

	public Worker(int id, ThreadContext ctx) {
		this.id = id;
		this.ctx = ctx;
	}


	private static final Comparator<Map.Entry<String, Integer>> KEYWORD_COMPARATOR = (e1, e2) -> {
		int c1 = e1.getValue();
		int c2 = e2.getValue();
		if (c1 != c2) return Integer.compare(c2, c1);
		return e1.getKey().compareTo(e2.getKey());
	};


	private void processEnglishText(String text, Map<String, Integer> localMap) {
		Set<String> uniqueWordsInArticle = new HashSet<>();
		String[] tokens = text.split("[ \\r\\n]+");

		for (String token : tokens) {
			String cleaned = token.toLowerCase().replaceAll("[^a-z]", "");

			if (!cleaned.isEmpty() && !ctx.linkingWords.contains(cleaned)) {
				uniqueWordsInArticle.add(cleaned);
			}
		}

		for (String word : uniqueWordsInArticle) {
			localMap.put(word, localMap.getOrDefault(word, 0) + 1);
		}
	}


	private void writeReports() throws IOException {
		try (PrintWriter writer = new PrintWriter("reports.txt")) {
			long duplicates = ctx.totalParsed.get() - ctx.globalList.size();
			writer.println("duplicates_found - " + duplicates);
			writer.println("unique_articles - " + ctx.globalList.size());

			int count;
			String bestAuthor = getTopKey(ctx.authorCounts).getKey();
			count = getTopKey(ctx.authorCounts).getValue();
			writer.println("best_author - " + bestAuthor + " " + count);

			String topLang = getTopBucket(ctx.languages).getKey();
			count = getTopBucket(ctx.languages).getValue();
			writer.println("top_language - " + topLang + " " + count);

			String topCat = getTopBucket(ctx.categories).getKey()
					.replaceAll(",", "")
					.replaceAll(" ", "_");
			count = getTopBucket(ctx.categories).getValue();
			writer.println("top_category - " + topCat + " " + count);

			String recentId = ctx.globalList.isEmpty() ? "" :
					ctx.articleRegistry.get(ctx.globalList.get(0).uuid).published
					+ " " + ctx.articleRegistry.get(ctx.globalList.get(0).uuid).url;
			writer.println("most_recent_article - " + recentId);

			String topKey = ctx.keywordListSnapshot.get(0).getKey();
			count = ctx.keywordListSnapshot.get(0).getValue();
			writer.println("top_keyword_en - " + topKey + " " + count);
		}
	}


	private Map.Entry<String, Integer> getTopKey(Map<String, Integer> map) {
		String bestKey = null;
		int maxCount = -1;

		for (Map.Entry<String, Integer> e : map.entrySet()) {
			int val = e.getValue();
			String key = e.getKey();

			if (val > maxCount) {
				maxCount = val;
				bestKey = key;
			} else if (val == maxCount) {
				if (bestKey == null || key.compareTo(bestKey) < 0) {
					bestKey = key;
				}
			}
		}
		return new AbstractMap.SimpleEntry<>(bestKey, maxCount);
	}


	private Map.Entry<String, Integer> getTopBucket(Set<String> validKeys) {
		String bestKey = null;
		int maxCount = -1;

		for (String key : validKeys) {
			List<String> list = ctx.outputBuckets.get(key);
			int count = (list == null) ? 0 : list.size();

			if (count > maxCount) {
				maxCount = count;
				bestKey = key;
			} else if (count == maxCount) {
				if (bestKey == null || key.compareTo(bestKey) < 0) {
					bestKey = key;
				}
			}
		}
		return new AbstractMap.SimpleEntry<>(bestKey, maxCount);
	}


	@Override
	public void run() {

		// Phase 1

		File file;
		while ((file = ctx.fileQueue.poll()) != null) {
			try (JsonParser parser = Main.mapper.getFactory().createParser(file)) {
				if (parser.nextToken() != JsonToken.START_ARRAY) {
					continue;
				}

				int localParsedCount = 0;

				while (parser.nextToken() != JsonToken.END_ARRAY) {
					Article article = Main.mapper.readValue(parser, Article.class);

					if (article.uuid == null || article.title == null) continue;

					localParsedCount++;

					Article stored = ctx.articleRegistry.computeIfAbsent(article.uuid, k -> article);
					stored.uuidCount.incrementAndGet();

					ctx.titleIndex
							.computeIfAbsent(article.title, k -> new AtomicInteger(0))
							.incrementAndGet();
				}

				if (localParsedCount > 0) {
					ctx.totalParsed.addAndGet(localParsedCount);
				}

			} catch (IOException e) {
				System.out.println(e.getMessage());
			}
		}

		try {
			ctx.barrier.await();
		} catch (InterruptedException | BrokenBarrierException e) {
			throw new RuntimeException(e);
		}

		// Phase 2

		List<Article> localGlobalBuffer = new ArrayList<>();
		Map<String, Integer> localKeywords = new HashMap<>();
		Map<String, Integer> localAuthors = new HashMap<>();

		List<String> keys = ctx.uuidSnapshot;
		int N = keys.size();
		int chunkSize = N / ctx.numThreads;
		int start = id * chunkSize;
		int end = (id == ctx.numThreads - 1) ? N : start + chunkSize;

		for (int i = start; i < end; i++) {
			String uuid = keys.get(i);
			Article art = ctx.articleRegistry.get(uuid);

			boolean uniqueId = art.uuidCount.get() == 1;
			boolean uniqueTitle = ctx.titleIndex.get(art.title).get() == 1;

			if (!uniqueId || !uniqueTitle) {
				continue;
			}

			if (art.categories != null && !art.categories.isEmpty()) {
				Set<String> uniqueCategories = new HashSet<>(art.categories);
				for (String cat : uniqueCategories) {
					if (ctx.categories.contains(cat)) {
						ctx.outputBuckets.computeIfAbsent(cat,
								k -> Collections.synchronizedList(new ArrayList<>())).add(art.uuid);
					}
				}
			}

			if (art.language != null && ctx.languages.contains(art.language)) {
				ctx.outputBuckets.computeIfAbsent(art.language,
						k -> Collections.synchronizedList(new ArrayList<>())).add(uuid);
			}

			localGlobalBuffer.add(art);

			if (art.author != null) {
				localAuthors.put(art.author, localAuthors.getOrDefault(art.author, 0) + 1);
			}

			if ("english".equals(art.language) && art.text != null) {
				processEnglishText(art.text, localKeywords);
			}
		}

		if (!localGlobalBuffer.isEmpty()) {
			Collections.sort(localGlobalBuffer);
			synchronized (ctx.globalList) {
				ctx.globalList.addAll(localGlobalBuffer);
			}
		}

		for (Map.Entry<String, Integer> entry : localKeywords.entrySet()) {
			ctx.keywordCounts.merge(entry.getKey(), entry.getValue(), Integer::sum);
		}

		for (Map.Entry<String, Integer> entry : localAuthors.entrySet()) {
			ctx.authorCounts.merge(entry.getKey(), entry.getValue(), Integer::sum);
		}

		try {
			ctx.barrier.await();
		} catch (InterruptedException | BrokenBarrierException e) {
			throw new RuntimeException(e);
		}

		// Phase 3

		List<Map.Entry<String, Integer>> keyList = ctx.keywordListSnapshot;
		int K = keyList.size();
		if (K > 0) {
			int kChunk = K / ctx.numThreads;
			int kStart = id * kChunk;
			int kEnd = (id == ctx.numThreads - 1) ? K : kStart + kChunk;

			if (kStart < kEnd) {
				Collections.sort(keyList.subList(kStart, kEnd), KEYWORD_COMPARATOR);
			}
		}

		try {
			ctx.barrier.await();
		} catch (InterruptedException | BrokenBarrierException e) {
			throw new RuntimeException(e);
		}

		// Phase 4

		if (ctx.areKeywordsProcessed.compareAndSet(false, true)) {
			Collections.sort(keyList, KEYWORD_COMPARATOR);

			try (PrintWriter writer = new PrintWriter("keywords_count.txt")) {
				for (Map.Entry<String, Integer> entry : keyList) {
					writer.println(entry.getKey() + " " + entry.getValue());
				}
			} catch (IOException e) {
				throw new RuntimeException(e);
			}
		}

		if (ctx.isGlobalProcessed.compareAndSet(false, true)) {
			Collections.sort(ctx.globalList);

			List<String> lines = ctx.globalList.stream()
					.map(a -> a.uuid + " " + a.published)
					.collect(Collectors.toList());

			Path path = Path.of("all_articles.txt");
			try {
				Files.write(path, lines);
			} catch (IOException e) {
				throw new RuntimeException(e);
			}
		}

		List<String> files = ctx.fileSnapshot;
		int totalFiles = files.size();

		while (true) {
			int idx = ctx.writeIdx.getAndIncrement();
			if (idx >= totalFiles) break;

			String fileName = files.get(idx);
			List<String> uuids = ctx.outputBuckets.get(fileName);

			if (uuids != null) {
				Collections.sort(uuids);

				String noCommas = fileName.replaceAll(",", "");
				String underlined = noCommas.replaceAll(" ", "_");
				String finalFileName = underlined + ".txt";

				Path path = Path.of(finalFileName);
				try {
					Files.write(path, uuids);
				} catch (IOException e) {
					throw new RuntimeException(e);
				}
			}
		}

		try {
			ctx.barrier.await();
		} catch (InterruptedException | BrokenBarrierException e) {
			throw new RuntimeException(e);
		}

		// Phase 5

		if (ctx.areReportsProcessed.compareAndSet(false, true)) {
			try {
				writeReports();
			} catch (IOException e) {
				throw new RuntimeException(e);
			}
		}
	}
}
