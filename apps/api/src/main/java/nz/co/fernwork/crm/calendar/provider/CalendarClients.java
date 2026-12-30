package nz.co.fernwork.crm.calendar.provider;

import java.util.EnumMap;
import java.util.Map;

/** The calendar client of each provider: Outlook and Google Calendar (docs/adr/0009, docs/adr/0018). */
public final class CalendarClients {

    private final Map<CalendarProvider, CalendarClient> clients;

    public CalendarClients(CalendarClient microsoft, CalendarClient google) {
        this.clients = new EnumMap<>(CalendarProvider.class);
        clients.put(CalendarProvider.MICROSOFT, microsoft);
        clients.put(CalendarProvider.GOOGLE, google);
    }

    public CalendarClient of(CalendarProvider provider) {
        return clients.get(provider);
    }
}
