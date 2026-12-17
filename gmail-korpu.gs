// Gmail korpusu: script.google.com uzerinde SENIN hesabinda isleyir.
// 1) Funksiya siyahisindan "qur" sec ve bir defe islet. Jurnalda gizli kod cixacaq.
// 2) Deploy > New deployment > Web app: Execute as = Me, Who has access = Anyone.

function qur() {
  var props = PropertiesService.getScriptProperties();
  var secret = props.getProperty('SECRET');
  if (!secret) {
    secret = Utilities.getUuid() + Utilities.getUuid();
    props.setProperty('SECRET', secret);
  }
  GmailApp.getInboxUnreadCount(); // Gmail icazesini istemek ucun
  CalendarApp.getDefaultCalendar().getName(); // Teqvim icazesi
  DriveApp.getRootFolder().getName(); // Drive icazesi
  Logger.log('Gizli kod: ' + secret);
}

function doPost(e) {
  try {
    var req = JSON.parse(e.postData.contents);
    var secret = PropertiesService.getScriptProperties().getProperty('SECRET');
    if (!secret || req.secret !== secret) return reply({ error: 'Icaze yoxdur' });

    if (req.action === 'search') {
      var threads = GmailApp.search(req.query || 'in:inbox', 0, 10);
      return reply({ threads: threads.map(function (t) {
        var m = t.getMessages().pop();
        return {
          id: t.getId(),
          from: m.getFrom(),
          subject: t.getFirstMessageSubject(),
          date: String(m.getDate()),
          unread: t.isUnread(),
          snippet: m.getPlainBody().slice(0, 200)
        };
      }) });
    }
    if (req.action === 'read') {
      var messages = GmailApp.getThreadById(req.id).getMessages().slice(-5);
      return reply({ messages: messages.map(function (m) {
        return {
          from: m.getFrom(),
          to: m.getTo(),
          date: String(m.getDate()),
          subject: m.getSubject(),
          body: m.getPlainBody().slice(0, 4000)
        };
      }) });
    }
    if (req.action === 'draft') {
      GmailApp.createDraft(req.to, req.subject, req.body);
      return reply({ result: 'Qaralama yaradildi' });
    }
    if (req.action === 'send') {
      GmailApp.sendEmail(req.to, req.subject, req.body);
      return reply({ result: 'Gonderildi' });
    }
    if (req.action === 'events') {
      var days = Math.min(Math.max(Number(req.days) || 1, 1), 31);
      var now = new Date();
      var events = CalendarApp.getDefaultCalendar().getEvents(now, new Date(now.getTime() + days * 86400000));
      return reply({ events: events.slice(0, 30).map(function (ev) {
        return { title: ev.getTitle(), start: String(ev.getStartTime()), end: String(ev.getEndTime()) };
      }) });
    }
    if (req.action === 'event') {
      var p = req.start.split(/[- :T]/).map(Number);
      var start = new Date(p[0], p[1] - 1, p[2], p[3], p[4]);
      var end = new Date(start.getTime() + (Number(req.minutes) || 60) * 60000);
      CalendarApp.getDefaultCalendar().createEvent(req.title, start, end);
      return reply({ result: 'Tedbir elave edildi' });
    }
    if (req.action === 'manage') {
      var th = GmailApp.getThreadById(req.id);
      if (req.op === 'read') th.markRead();
      else if (req.op === 'unread') th.markUnread();
      else if (req.op === 'archive') th.moveToArchive();
      else if (req.op === 'star') th.getMessages().pop().star();
      else if (req.op === 'trash') th.moveToTrash();
      else return reply({ error: 'Namelum op' });
      return reply({ result: 'Edildi' });
    }
    if (req.action === 'reply') {
      GmailApp.getThreadById(req.id).reply(req.body);
      return reply({ result: 'Cavab gonderildi' });
    }
    if (req.action === 'drive') {
      var q = String(req.query || '').replace(/[\\"]/g, '');
      var it = DriveApp.searchFiles('title contains "' + q + '" and trashed = false');
      var files = [];
      while (it.hasNext() && files.length < 10) {
        var f = it.next();
        files.push({ name: f.getName(), url: f.getUrl(), updated: String(f.getLastUpdated()) });
      }
      return reply({ files: files });
    }
    return reply({ error: 'Namelum emeliyyat' });
  } catch (err) {
    return reply({ error: String(err) });
  }
}

function reply(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}
