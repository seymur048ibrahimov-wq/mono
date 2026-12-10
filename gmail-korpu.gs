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
    return reply({ error: 'Namelum emeliyyat' });
  } catch (err) {
    return reply({ error: String(err) });
  }
}

function reply(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}
