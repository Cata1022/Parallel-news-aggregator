import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class ThreadContext {
	int numThreads;

	ConcurrentLinkedQueue<File> fileQueue;

	Set<String> categories;
	Set<String> languages;
	Set<String> linkingWords;

	ConcurrentHashMap<String, Article> articleRegistry = new ConcurrentHashMap<>();
	ConcurrentHashMap<String, AtomicInteger> titleIndex = new ConcurrentHashMap<>();
	ConcurrentHashMap<String, List<String>> outputBuckets = new ConcurrentHashMap<>();
	ConcurrentHashMap<String, Integer> authorCounts = new ConcurrentHashMap<>();
	ConcurrentHashMap<String, Integer> keywordCounts = new ConcurrentHashMap<>();

	volatile List<String> uuidSnapshot;
	volatile List<String> fileSnapshot;
	volatile List<Map.Entry<String, Integer>> keywordListSnapshot;

	AtomicInteger writeIdx = new AtomicInteger(0);
	AtomicInteger totalParsed = new AtomicInteger(0);

	AtomicBoolean isGlobalProcessed = new AtomicBoolean(false);
	AtomicBoolean areKeywordsProcessed = new AtomicBoolean(false);
	AtomicBoolean areReportsProcessed = new AtomicBoolean(false);

	final ArrayList<Article> globalList = new ArrayList<>();

	CyclicBarrier barrier;

	public ThreadContext(int numThreads, List<File> files, Set<String> cats,
						 Set<String> langs, Set<String> linkingWords) {

		this.numThreads = numThreads;
		this.fileQueue = new ConcurrentLinkedQueue<>(files);
		this.categories = cats;
		this.languages = langs;
		this.linkingWords = linkingWords;

		this.barrier = new CyclicBarrier(numThreads, new Runnable() {
			private int phase = 0;

			@Override
			public void run() {
				phase++;
				switch (phase) {
					case 1:
						if (uuidSnapshot == null) {
							uuidSnapshot = new ArrayList<>(articleRegistry.keySet());
						}
					break;
					case 2:
						fileSnapshot = new ArrayList<>(outputBuckets.keySet());
						keywordListSnapshot = new ArrayList<>(keywordCounts.entrySet());
						titleIndex.clear();
					break;
				}
			}
		});
	}
}
