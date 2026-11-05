package io.github.jzcool666.videodesk.reading;

import static io.github.jzcool666.videodesk.reading.SuggestionModels.*;

public interface SuggestionModel {
    Generated generate(Snapshot snapshot);
    class Failure extends RuntimeException {
        public Failure(String message) {super(message);}
    }
}
