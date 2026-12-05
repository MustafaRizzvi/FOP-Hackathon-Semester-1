package campus.email;

import java.nio.file.Path;

public interface EmailSender {

    void send(
            String recipient,
            String subject,
            String message,
            Path attachment
    ) throws Exception;
}
