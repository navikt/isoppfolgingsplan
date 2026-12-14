package no.nav.syfo.infrastructure.kafka.budstikka

import no.nav.budstikka.contract.Arbeidsgiversak
import no.nav.budstikka.contract.Arbeidsgivervarsel
import no.nav.budstikka.contract.Budstikka
import no.nav.budstikka.contract.EncodedDispatch
import no.nav.budstikka.contract.EventId
import no.nav.budstikka.contract.Orgnummer
import no.nav.budstikka.contract.PersonIdentifier
import no.nav.budstikka.contract.SendingWindow
import no.nav.syfo.domain.Foresporsel
import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.ProducerRecord
import org.slf4j.LoggerFactory
import kotlin.time.toKotlinInstant

class BudstikkaProducer(
    private val producer: KafkaProducer<String, String>,
) {
    fun sendNarmesteLederVarsel(foresporsel: Foresporsel): Result<Foresporsel> =
        try {
            val dispatch =
                Budstikka.arbeidsgivervarselCreate(
                    eventId = EventId(foresporsel.uuid),
                    reference = foresporsel.uuid.toString(),
                    orgnummer = Orgnummer(foresporsel.virksomhetsnummer.value),
                    recipient =
                        Arbeidsgivervarsel.NarmesteLeder(
                            sykmeldt = PersonIdentifier(foresporsel.arbeidstakerPersonident.value),
                        ),
                    htmlEmail =
                        Arbeidsgivervarsel.HtmlEmailNotification(
                            emailTitle = EMAIL_TITLE,
                            emailHtmlBody = EMAIL_BODY,
                        ),
                    sakstype = Arbeidsgiversak.Type.OPPFOLGINGSPLAN,
                    text = MESSAGE_TEXT,
                    messageType = Arbeidsgivervarsel.MessageType.BESKJED,
                    visibleUntil = foresporsel.createdAt.plusWeeks(VISIBLE_WEEKS).toInstant().toKotlinInstant(),
                    sendingWindow = SendingWindow.BUDSTIKKA_OPENING_HOURS,
                )

            producer.send(dispatch.toProducerRecord()).get()
            Result.success(foresporsel)
        } catch (e: Exception) {
            log.error("Failed to send Budstikka notification for foresporsel {}", foresporsel.uuid, e)
            Result.failure(e)
        }

    private fun EncodedDispatch.toProducerRecord() =
        ProducerRecord(topic, key, value).apply {
            headerBytes().forEach { (name, bytes) ->
                headers().add(name, bytes)
            }
        }

    companion object {
        private val log = LoggerFactory.getLogger(this::class.java)

        private const val VISIBLE_WEEKS = 4L
        private const val MESSAGE_TEXT = "Vi trenger en oppfølgingsplan fra deg"
        private const val EMAIL_TITLE = "Nav ber om oppfølgingsplan"
        private const val EMAIL_BODY =
            """Hei,
<br /><br />
Nav ber om at du sender inn oppfølgingsplan for en av dine ansatte som er sykmeldt.
<br /><br />
<p style="font-weight: 600; margin: 0 0 12px 0;">Slik gjør du det:</p>
<ol>
    <li>Logg inn på Min side - arbeidsgiver.</li>
    <li>&#x1F514; Klikk på bjella. Der finner du meldingen om å lage oppfølgingsplan.</li>
</ol>
<hr>
Har du spørsmål? Ring oss på 55 55 33 36.
<br /><br />
Du kan ikke svare på denne meldingen.
<br /><br />
Vennlig hilsen Nav."""
    }
}
