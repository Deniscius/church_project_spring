package com.eyram.dev.church_project_spring.business.service.email;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;

import static org.assertj.core.api.Assertions.assertThat;

/** Interroge un petit annuaire local qui répond comme ceux d'Internet. */
class MailDomainLookupTest {

    private static final int A = 1;
    private static final int MX = 15;

    private DatagramSocket socket;
    private MailDomainLookup lookup;

    @BeforeEach
    void start() throws Exception {
        socket = new DatagramSocket(0, InetAddress.getLoopbackAddress());
        lookup = new MailDomainLookup("dns://127.0.0.1:" + socket.getLocalPort());
        Thread server = new Thread(this::serve, "annuaire");
        server.setDaemon(true);
        server.start();
    }

    @AfterEach
    void stop() {
        socket.close();
    }

    @Test
    void knowsWhichDomainsReceiveMail() {
        assertThat(lookup.ask("courrier.example")).isEqualTo(MailDomainLookup.Answer.MAIL);
        assertThat(lookup.ask("site.example")).as("sans serveur de courrier, mais avec un site").isEqualTo(MailDomainLookup.Answer.MAIL);
        assertThat(lookup.ask("refuse.example")).as("déclare ne rien recevoir").isEqualTo(MailDomainLookup.Answer.NO_MAIL);
        assertThat(lookup.ask("vide.example")).as("existe, sans courrier ni site").isEqualTo(MailDomainLookup.Answer.NO_MAIL);
        assertThat(lookup.ask("inconnu.example")).as("n'existe pas").isEqualTo(MailDomainLookup.Answer.NO_MAIL);
        assertThat(lookup.ask("panne.example")).as("annuaire en panne").isEqualTo(MailDomainLookup.Answer.UNKNOWN);
    }

    private void serve() {
        byte[] buffer = new byte[512];
        while (!socket.isClosed()) {
            try {
                DatagramPacket question = new DatagramPacket(buffer, buffer.length);
                socket.receive(question);
                byte[] answer = answer(buffer, question.getLength());
                socket.send(new DatagramPacket(answer, answer.length, question.getSocketAddress()));
            } catch (Exception closed) {
                return;
            }
        }
    }

    private static byte[] answer(byte[] question, int length) {
        int at = 12;
        StringBuilder name = new StringBuilder();
        while (question[at] != 0) {
            name.append(new String(question, at + 1, question[at])).append('.');
            at += question[at] + 1;
        }
        int type = question[at + 2];
        int end = at + 5;
        String domain = name.toString();
        byte[] data = null;
        if (type == MX && domain.startsWith("courrier.")) data = new byte[]{0, 10, 2, 'm', 'x', (byte) 0xC0, 12};
        if (type == MX && domain.startsWith("refuse.")) data = new byte[]{0, 0, 0};
        if (type == A && (domain.startsWith("site.") || domain.startsWith("refuse."))) data = new byte[]{10, 0, 0, 1};
        int code = domain.startsWith("inconnu.") ? 3 : domain.startsWith("panne.") ? 2 : 0;

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(new byte[]{question[0], question[1], (byte) 0x85, (byte) (0x80 | code), 0, 1, 0, (byte) (data == null ? 0 : 1), 0, 0, 0, 0});
        out.write(question, 12, end - 12);
        if (data != null) {
            out.writeBytes(new byte[]{(byte) 0xC0, 12, 0, (byte) type, 0, 1, 0, 0, 0, 60, 0, (byte) data.length});
            out.writeBytes(data);
        }
        return out.toByteArray();
    }
}
