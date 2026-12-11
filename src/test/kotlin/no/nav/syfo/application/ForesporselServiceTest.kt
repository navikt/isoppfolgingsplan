package no.nav.syfo.application

import io.mockk.*
import kotlinx.coroutines.runBlocking
import no.nav.syfo.ExternalMockEnvironment
import no.nav.syfo.UserConstants
import no.nav.syfo.generator.generateDocumentComponent
import no.nav.syfo.generator.generateForesporsel
import no.nav.syfo.infrastructure.database.dropData
import no.nav.syfo.infrastructure.database.repository.ForesporselRepository
import no.nav.syfo.infrastructure.journalforing.JournalforingService
import no.nav.syfo.infrastructure.kafka.VarselProducer
import no.nav.syfo.infrastructure.kafka.budstikka.BudstikkaProducer
import no.nav.syfo.shouldBeEqualTo
import no.nav.syfo.shouldNotBeEqualTo
import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.clients.producer.RecordMetadata
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.Future

class ForesporselServiceTest {
    private val externalMockEnvironment = ExternalMockEnvironment.instance
    private val database = externalMockEnvironment.database
    private val kafkaProducerMock = mockk<KafkaProducer<String, String>>()
    private val varselProducer =
        VarselProducer(narmesteLederVarselProducer = BudstikkaProducer(kafkaProducerMock))
    private val journalforingService =
        JournalforingService(
            dokarkivClient = externalMockEnvironment.dokarkivClient,
            eregClient = externalMockEnvironment.eregClient,
            pdfClient = externalMockEnvironment.pdfClient,
            isJournalforingRetryEnabled = externalMockEnvironment.environment.isJournalforingRetryEnabled,
        )
    private val foresporselRepository = ForesporselRepository(database)
    private val foresporselService =
        ForesporselService(
            varselProducer = varselProducer,
            repository = foresporselRepository,
            journalforingService = journalforingService,
        )

    @BeforeEach
    fun setup() {
        clearAllMocks()
        coEvery { kafkaProducerMock.send(any()) } returns mockk<Future<RecordMetadata>>(relaxed = true)
        database.dropData()
    }

    @Test
    fun `createForesporsel stores`() {
        val foresporsel =
            foresporselService.createForesporsel(
                arbeidstakerPersonident = UserConstants.ARBEIDSTAKER_PERSONIDENT,
                veilederident = UserConstants.VEILEDER_IDENT,
                virksomhetsnummer = UserConstants.VIRKSOMHETSNUMMER,
                narmestelederPersonident = UserConstants.NARMESTELEDER_FNR,
                document = generateDocumentComponent(),
            )

        val stored = foresporselService.getForesporsler(UserConstants.ARBEIDSTAKER_PERSONIDENT)
        stored.size shouldBeEqualTo 1
        val storedForesporsel = stored[0]
        storedForesporsel.uuid shouldBeEqualTo foresporsel.uuid
        storedForesporsel.journalpostId shouldBeEqualTo null
        storedForesporsel.document shouldBeEqualTo foresporsel.document
    }

    @Test
    fun journalforing() {
        val foresporsel = foresporselRepository.createForesporsel(generateForesporsel())

        runBlocking {
            foresporselService.journalforForesporsler()
        }

        val stored = foresporselService.getForesporsler(UserConstants.ARBEIDSTAKER_PERSONIDENT)
        stored.size shouldBeEqualTo 1
        val storedForesporsel = stored[0]
        storedForesporsel.uuid shouldBeEqualTo foresporsel.uuid
        storedForesporsel.journalpostId shouldNotBeEqualTo null
    }

    @Test
    fun `sends unpublished foresporsel to narmeste leder`() {
        val foresporsel = foresporselRepository.createForesporsel(generateForesporsel())

        val results = foresporselService.publishedNarmestelederVarsler()
        results.size shouldBeEqualTo 1
        assertTrue(results.any { it.isSuccess })

        val producerRecordSlot = slot<ProducerRecord<String, String>>()
        verify(exactly = 1) { kafkaProducerMock.send(capture(producerRecordSlot)) }

        val record = producerRecordSlot.captured
        record.topic() shouldBeEqualTo "team-esyfo.budstikka.v1"
        record.key() shouldBeEqualTo UserConstants.VIRKSOMHETSNUMMER.value
        record.headers().lastHeader("eventId").value().decodeToString() shouldBeEqualTo
            foresporsel.uuid.toString()
        record.value().contains("\"sakstype\":\"OPPFOLGINGSPLAN\"") shouldBeEqualTo true
        record.value().contains(
            "\"visibleUntil\":\"${foresporsel.createdAt.plusWeeks(4).toInstant()}\"",
        ) shouldBeEqualTo true

        assertTrue(foresporselService.publishedNarmestelederVarsler().isEmpty())
    }

    @Test
    fun `does not send published foresporsel to narmeste leder`() {
        val foresporsel = foresporselRepository.createForesporsel(generateForesporsel())
        foresporselRepository.setPublishedAt(foresporsel.uuid)

        val results = foresporselService.publishedNarmestelederVarsler()
        assertTrue(results.isEmpty())
    }

    @Test
    fun `send to narmeste leder fails when kafka producer fails`() {
        coEvery { kafkaProducerMock.send(any()) } throws Exception("Kafka error")
        foresporselRepository.createForesporsel(generateForesporsel())

        val results = foresporselService.publishedNarmestelederVarsler()
        results.size shouldBeEqualTo 1
        assertTrue(results.any { it.isFailure })
    }
}
