import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

@JsonIgnoreProperties(ignoreUnknown = true)
public class Article implements Comparable<Article> {
	public String uuid;
	public String title;
	public String url;
	public String author;
	public String text;
	public String published;
	public String language;
	public List<String> categories;

	final AtomicInteger uuidCount = new AtomicInteger(0);

	@Override
	public int compareTo(Article other) {
		int dateCmp = other.published.compareTo(this.published);
		if (dateCmp != 0)
			return dateCmp;
		return this.uuid.compareTo(other.uuid);
	}
}
