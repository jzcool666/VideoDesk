package com.example.server.reading;

import static com.example.server.reading.SuggestionModels.*;

public interface SuggestionModel {
    Generated generate(Snapshot snapshot);
    class Failure extends RuntimeException {
        public Failure(String message) {super(message);}
    }
}
