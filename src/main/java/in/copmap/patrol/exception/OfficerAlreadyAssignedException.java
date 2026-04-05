package in.copmap.patrol.exception;
public class OfficerAlreadyAssignedException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public OfficerAlreadyAssignedException(String message) { super(message); }
}
