package com.eyram.dev.church_project_spring.business.service.email;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.naming.NameNotFoundException;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.directory.InitialDirContext;
import java.util.Hashtable;

/** Demande à l'annuaire d'Internet (DNS) si un domaine reçoit du courrier. */
@Component
public class MailDomainLookup {

    /** UNKNOWN : l'annuaire n'a pas répondu ; on ne refuse jamais une adresse pour cette raison. */
    public enum Answer { MAIL, NO_MAIL, UNKNOWN }

    private final String directory;

    /** « dns: » : l'annuaire réglé sur la machine. */
    public MailDomainLookup(@Value("${app.mail.dns:dns:}") String directory) {
        this.directory = directory;
    }

    public Answer ask(String domain) {
        Hashtable<String, String> settings = new Hashtable<>();
        settings.put("java.naming.factory.initial", "com.sun.jndi.dns.DnsContextFactory");
        settings.put("java.naming.provider.url", directory);
        settings.put("com.sun.jndi.dns.timeout.initial", "1000");
        settings.put("com.sun.jndi.dns.timeout.retries", "2");
        try {
            InitialDirContext dns = new InitialDirContext(settings);
            try {
                Attribute servers = dns.getAttributes(domain, new String[]{"MX"}).get("MX");
                if (servers != null && servers.size() > 0) {
                    return refusesMail(servers) ? Answer.NO_MAIL : Answer.MAIL;
                }
                // Sans serveur de courrier déclaré, les messages vont à l'adresse du site lui-même.
                for (String type : new String[]{"A", "AAAA"}) {
                    if (dns.getAttributes(domain, new String[]{type}).size() > 0) {
                        return Answer.MAIL;
                    }
                }
                return Answer.NO_MAIL;
            } finally {
                dns.close();
            }
        } catch (NameNotFoundException ex) {
            return Answer.NO_MAIL;
        } catch (NamingException ex) {
            return Answer.UNKNOWN;
        }
    }

    /** « 0 . » : le domaine déclare ne jamais recevoir de courrier. */
    private static boolean refusesMail(Attribute servers) throws NamingException {
        NamingEnumeration<?> all = servers.getAll();
        while (all.hasMore()) {
            if (!all.next().toString().matches("\\d+\\s+\\.?")) {
                return false;
            }
        }
        return true;
    }
}
