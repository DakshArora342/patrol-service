package in.copmap.patrol.exception;
public class PatrolNotFoundException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public PatrolNotFoundException(String message) { super(message); }
}
