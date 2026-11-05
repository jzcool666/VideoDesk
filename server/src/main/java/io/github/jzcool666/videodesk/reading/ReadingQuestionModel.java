package io.github.jzcool666.videodesk.reading;

public interface ReadingQuestionModel {
    ReadingQuestionModels.Generated answer(ReadingQuestionModels.Snapshot selection);
    class Failure extends RuntimeException {
        public Failure(String message) {super(message);}
    }
}
