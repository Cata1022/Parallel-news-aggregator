CP = .:libs/jackson-core-2.16.1.jar:libs/jackson-annotations-2.16.1.jar:libs/jackson-databind-2.16.1.jar

MAIN = Main

build:
	javac -cp $(CP) *.java

run:
	java -cp $(CP) $(MAIN) $(ARGS)

clean:
	rm -f *.class