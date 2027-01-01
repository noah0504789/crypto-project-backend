package org.example.notification.infra.config

import com.mongodb.ConnectionString
import com.mongodb.MongoClientSettings
import com.mongodb.ReadPreference
import com.mongodb.TransactionOptions
import com.mongodb.WriteConcern
import com.mongodb.client.MongoClient
import com.mongodb.client.MongoClients
import com.mongodb.connection.ConnectionPoolSettings
import io.micrometer.observation.ObservationRegistry
import org.bson.UuidRepresentation
import org.example.common.mongo.SnakeCaseFieldNamingStrategy
import org.example.common.mongo.converter.DateToLocalDateTimeConverter
import org.example.common.mongo.converter.LocalDateTimeToDateConverter
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Primary
import org.springframework.data.mongodb.MongoDatabaseFactory
import org.springframework.data.mongodb.MongoTransactionManager
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.data.mongodb.core.SimpleMongoClientDatabaseFactory
import org.springframework.data.mongodb.core.convert.DefaultDbRefResolver
import org.springframework.data.mongodb.core.convert.DefaultMongoTypeMapper
import org.springframework.data.mongodb.core.convert.MappingMongoConverter
import org.springframework.data.mongodb.core.convert.MongoCustomConversions
import org.springframework.data.mongodb.core.mapping.MongoMappingContext
import org.springframework.data.mongodb.observability.ContextProviderFactory
import org.springframework.data.mongodb.observability.MongoObservationCommandListener
import org.springframework.data.mongodb.repository.config.EnableMongoRepositories
import java.util.concurrent.TimeUnit

@EnableMongoRepositories(basePackages = ["org.example"], mongoTemplateRef = "primaryMongoTemplate")
@Configuration
class MongoConfig {

    @Value("\${spring.data.mongodb.uri}")
    private lateinit var mongoUri: String

    @Value("\${mongo.db}")
    private lateinit var mongoDb: String

    @Bean
    fun mongoMappingContext(conversions: MongoCustomConversions): MongoMappingContext = MongoMappingContext().apply {
        setSimpleTypeHolder(conversions.simpleTypeHolder)
        setFieldNamingStrategy(SnakeCaseFieldNamingStrategy())
        isAutoIndexCreation = true
    }

    @Bean
    fun mongoCustomConversions(): MongoCustomConversions =
        MongoCustomConversions(listOf(LocalDateTimeToDateConverter(), DateToLocalDateTimeConverter()))

    @Bean
    fun mongoClient(registry: ObservationRegistry): MongoClient {
        val poolSettings = ConnectionPoolSettings.builder()
            .minSize(20)
            .maxSize(200)
            .maxWaitTime(500, TimeUnit.MILLISECONDS)
            .maxConnectionIdleTime(30, TimeUnit.MINUTES)
            .maxConnectionLifeTime(4, TimeUnit.HOURS)
            .build()

        val settings = MongoClientSettings.builder()
            .applyConnectionString(ConnectionString(mongoUri))
            .uuidRepresentation(UuidRepresentation.STANDARD)
            .writeConcern(WriteConcern.ACKNOWLEDGED)
            .readPreference(ReadPreference.primary())
            .applyToConnectionPoolSettings { it.applySettings(poolSettings) }
            .contextProvider(ContextProviderFactory.create(registry))
            .addCommandListener(MongoObservationCommandListener(registry))
            .build()

        return MongoClients.create(settings)
    }

    @Bean
    fun mongoDatabaseFactory(mongoClient: MongoClient): MongoDatabaseFactory =
        SimpleMongoClientDatabaseFactory(mongoClient, mongoDb)

    @Bean
    fun mappingMongoConverter(
        mongoDatabaseFactory: MongoDatabaseFactory,
        context: MongoMappingContext,
        conversions: MongoCustomConversions,
    ): MappingMongoConverter = MappingMongoConverter(DefaultDbRefResolver(mongoDatabaseFactory), context).apply {
        setTypeMapper(DefaultMongoTypeMapper(null))
        setCustomConversions(conversions)
        afterPropertiesSet()
    }

    @Primary
    @Bean("primaryMongoTemplate")
    fun primaryMongoTemplate(
        mongoDatabaseFactory: MongoDatabaseFactory,
        converter: MappingMongoConverter,
    ): MongoTemplate = MongoTemplate(mongoDatabaseFactory, converter).apply {
        setReadPreference(ReadPreference.primary())
    }

    @Bean("secondaryMongoTemplate")
    fun secondaryMongoTemplate(
        mongoDatabaseFactory: MongoDatabaseFactory,
        converter: MappingMongoConverter,
    ): MongoTemplate = MongoTemplate(mongoDatabaseFactory, converter).apply {
        setReadPreference(ReadPreference.secondaryPreferred())
    }

    @Bean("notificationMongoTransactionManager")
    fun notificationMongoTransactionManager(mongoDatabaseFactory: MongoDatabaseFactory): MongoTransactionManager {
        val transactionOptions = TransactionOptions.builder()
            .readPreference(ReadPreference.primary())
            .writeConcern(WriteConcern.ACKNOWLEDGED)
            .build()

        return MongoTransactionManager(mongoDatabaseFactory, transactionOptions)
    }
}
