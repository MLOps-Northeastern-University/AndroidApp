# API_NOTES

## javap dump (android-36 android.jar)
### android.health.connect.HealthConnectManager
Compiled from "HealthConnectManager.java"
public class android.health.connect.HealthConnectManager {
  public static final java.lang.String ACTION_MANAGE_HEALTH_PERMISSIONS;
  public static final java.lang.String ACTION_REQUEST_EXERCISE_ROUTE;
  public static final java.lang.String CATEGORY_HEALTH_PERMISSIONS;
  public static final java.lang.String EXTRA_EXERCISE_ROUTE;
  public static final java.lang.String EXTRA_SESSION_ID;
  android.health.connect.HealthConnectManager();
  public <T> void aggregate(android.health.connect.AggregateRecordsRequest<T>, java.util.concurrent.Executor, android.os.OutcomeReceiver<android.health.connect.AggregateRecordsResponse<T>, android.health.connect.HealthConnectException>);
  public <T> void aggregateGroupByDuration(android.health.connect.AggregateRecordsRequest<T>, java.time.Duration, java.util.concurrent.Executor, android.os.OutcomeReceiver<java.util.List<android.health.connect.AggregateRecordsGroupedByDurationResponse<T>>, android.health.connect.HealthConnectException>);
  public <T> void aggregateGroupByPeriod(android.health.connect.AggregateRecordsRequest<T>, java.time.Period, java.util.concurrent.Executor, android.os.OutcomeReceiver<java.util.List<android.health.connect.AggregateRecordsGroupedByPeriodResponse<T>>, android.health.connect.HealthConnectException>);
  public void createMedicalDataSource(android.health.connect.CreateMedicalDataSourceRequest, java.util.concurrent.Executor, android.os.OutcomeReceiver<android.health.connect.datatypes.MedicalDataSource, android.health.connect.HealthConnectException>);
  public void deleteMedicalDataSourceWithData(java.lang.String, java.util.concurrent.Executor, android.os.OutcomeReceiver<java.lang.Void, android.health.connect.HealthConnectException>);
  public void deleteMedicalResources(android.health.connect.DeleteMedicalResourcesRequest, java.util.concurrent.Executor, android.os.OutcomeReceiver<java.lang.Void, android.health.connect.HealthConnectException>);
  public void deleteMedicalResources(java.util.List<android.health.connect.MedicalResourceId>, java.util.concurrent.Executor, android.os.OutcomeReceiver<java.lang.Void, android.health.connect.HealthConnectException>);
  public void deleteRecords(java.lang.Class<? extends android.health.connect.datatypes.Record>, android.health.connect.TimeRangeFilter, java.util.concurrent.Executor, android.os.OutcomeReceiver<java.lang.Void, android.health.connect.HealthConnectException>);
  public void deleteRecords(java.util.List<android.health.connect.RecordIdFilter>, java.util.concurrent.Executor, android.os.OutcomeReceiver<java.lang.Void, android.health.connect.HealthConnectException>);
  public void getChangeLogToken(android.health.connect.changelog.ChangeLogTokenRequest, java.util.concurrent.Executor, android.os.OutcomeReceiver<android.health.connect.changelog.ChangeLogTokenResponse, android.health.connect.HealthConnectException>);
  public void getChangeLogs(android.health.connect.changelog.ChangeLogsRequest, java.util.concurrent.Executor, android.os.OutcomeReceiver<android.health.connect.changelog.ChangeLogsResponse, android.health.connect.HealthConnectException>);
  public void getMedicalDataSources(android.health.connect.GetMedicalDataSourcesRequest, java.util.concurrent.Executor, android.os.OutcomeReceiver<java.util.List<android.health.connect.datatypes.MedicalDataSource>, android.health.connect.HealthConnectException>);
  public void getMedicalDataSources(java.util.List<java.lang.String>, java.util.concurrent.Executor, android.os.OutcomeReceiver<java.util.List<android.health.connect.datatypes.MedicalDataSource>, android.health.connect.HealthConnectException>);
  public void insertRecords(java.util.List<android.health.connect.datatypes.Record>, java.util.concurrent.Executor, android.os.OutcomeReceiver<android.health.connect.InsertRecordsResponse, android.health.connect.HealthConnectException>);
  public void readMedicalResources(android.health.connect.ReadMedicalResourcesRequest, java.util.concurrent.Executor, android.os.OutcomeReceiver<android.health.connect.ReadMedicalResourcesResponse, android.health.connect.HealthConnectException>);
  public void readMedicalResources(java.util.List<android.health.connect.MedicalResourceId>, java.util.concurrent.Executor, android.os.OutcomeReceiver<java.util.List<android.health.connect.datatypes.MedicalResource>, android.health.connect.HealthConnectException>);
  public <T extends android.health.connect.datatypes.Record> void readRecords(android.health.connect.ReadRecordsRequest<T>, java.util.concurrent.Executor, android.os.OutcomeReceiver<android.health.connect.ReadRecordsResponse<T>, android.health.connect.HealthConnectException>);
  public void updateRecords(java.util.List<android.health.connect.datatypes.Record>, java.util.concurrent.Executor, android.os.OutcomeReceiver<java.lang.Void, android.health.connect.HealthConnectException>);
  public void upsertMedicalResources(java.util.List<android.health.connect.UpsertMedicalResourceRequest>, java.util.concurrent.Executor, android.os.OutcomeReceiver<java.util.List<android.health.connect.datatypes.MedicalResource>, android.health.connect.HealthConnectException>);
}
### android.health.connect.HealthConnectException
Compiled from "HealthConnectException.java"
public class android.health.connect.HealthConnectException extends java.lang.RuntimeException {
  public static final int ERROR_DATA_SYNC_IN_PROGRESS;
  public static final int ERROR_INTERNAL;
  public static final int ERROR_INVALID_ARGUMENT;
  public static final int ERROR_IO;
  public static final int ERROR_RATE_LIMIT_EXCEEDED;
  public static final int ERROR_REMOTE;
  public static final int ERROR_SECURITY;
  public static final int ERROR_UNKNOWN;
  public static final int ERROR_UNSUPPORTED_OPERATION;
  android.health.connect.HealthConnectException();
  public int getErrorCode();
}
### android.health.connect.HealthPermissions
Compiled from "HealthPermissions.java"
public final class android.health.connect.HealthPermissions {
  public static final java.lang.String READ_ACTIVE_CALORIES_BURNED;
  public static final java.lang.String READ_ACTIVITY_INTENSITY;
  public static final java.lang.String READ_BASAL_BODY_TEMPERATURE;
  public static final java.lang.String READ_BASAL_METABOLIC_RATE;
  public static final java.lang.String READ_BLOOD_GLUCOSE;
  public static final java.lang.String READ_BLOOD_PRESSURE;
  public static final java.lang.String READ_BODY_FAT;
  public static final java.lang.String READ_BODY_TEMPERATURE;
  public static final java.lang.String READ_BODY_WATER_MASS;
  public static final java.lang.String READ_BONE_MASS;
  public static final java.lang.String READ_CERVICAL_MUCUS;
  public static final java.lang.String READ_DISTANCE;
  public static final java.lang.String READ_ELEVATION_GAINED;
  public static final java.lang.String READ_EXERCISE;
  public static final java.lang.String READ_EXERCISE_ROUTES;
  public static final java.lang.String READ_FLOORS_CLIMBED;
  public static final java.lang.String READ_HEALTH_DATA_HISTORY;
  public static final java.lang.String READ_HEALTH_DATA_IN_BACKGROUND;
  public static final java.lang.String READ_HEART_RATE;
  public static final java.lang.String READ_HEART_RATE_VARIABILITY;
  public static final java.lang.String READ_HEIGHT;
  public static final java.lang.String READ_HYDRATION;
  public static final java.lang.String READ_INTERMENSTRUAL_BLEEDING;
  public static final java.lang.String READ_LEAN_BODY_MASS;
  public static final java.lang.String READ_MEDICAL_DATA_ALLERGIES_INTOLERANCES;
  public static final java.lang.String READ_MEDICAL_DATA_CONDITIONS;
  public static final java.lang.String READ_MEDICAL_DATA_LABORATORY_RESULTS;
  public static final java.lang.String READ_MEDICAL_DATA_MEDICATIONS;
  public static final java.lang.String READ_MEDICAL_DATA_PERSONAL_DETAILS;
  public static final java.lang.String READ_MEDICAL_DATA_PRACTITIONER_DETAILS;
  public static final java.lang.String READ_MEDICAL_DATA_PREGNANCY;
  public static final java.lang.String READ_MEDICAL_DATA_PROCEDURES;
  public static final java.lang.String READ_MEDICAL_DATA_SOCIAL_HISTORY;
  public static final java.lang.String READ_MEDICAL_DATA_VACCINES;
  public static final java.lang.String READ_MEDICAL_DATA_VISITS;
  public static final java.lang.String READ_MEDICAL_DATA_VITAL_SIGNS;
  public static final java.lang.String READ_MENSTRUATION;
  public static final java.lang.String READ_MINDFULNESS;
  public static final java.lang.String READ_NUTRITION;
  public static final java.lang.String READ_OVULATION_TEST;
  public static final java.lang.String READ_OXYGEN_SATURATION;
  public static final java.lang.String READ_PLANNED_EXERCISE;
  public static final java.lang.String READ_POWER;
  public static final java.lang.String READ_RESPIRATORY_RATE;
  public static final java.lang.String READ_RESTING_HEART_RATE;
  public static final java.lang.String READ_SEXUAL_ACTIVITY;
  public static final java.lang.String READ_SKIN_TEMPERATURE;
  public static final java.lang.String READ_SLEEP;
  public static final java.lang.String READ_SPEED;
  public static final java.lang.String READ_STEPS;
  public static final java.lang.String READ_TOTAL_CALORIES_BURNED;
  public static final java.lang.String READ_VO2_MAX;
  public static final java.lang.String READ_WEIGHT;
  public static final java.lang.String READ_WHEELCHAIR_PUSHES;
  public static final java.lang.String WRITE_ACTIVE_CALORIES_BURNED;
  public static final java.lang.String WRITE_ACTIVITY_INTENSITY;
  public static final java.lang.String WRITE_BASAL_BODY_TEMPERATURE;
  public static final java.lang.String WRITE_BASAL_METABOLIC_RATE;
  public static final java.lang.String WRITE_BLOOD_GLUCOSE;
  public static final java.lang.String WRITE_BLOOD_PRESSURE;
  public static final java.lang.String WRITE_BODY_FAT;
  public static final java.lang.String WRITE_BODY_TEMPERATURE;
  public static final java.lang.String WRITE_BODY_WATER_MASS;
  public static final java.lang.String WRITE_BONE_MASS;
  public static final java.lang.String WRITE_CERVICAL_MUCUS;
  public static final java.lang.String WRITE_DISTANCE;
  public static final java.lang.String WRITE_ELEVATION_GAINED;
  public static final java.lang.String WRITE_EXERCISE;
  public static final java.lang.String WRITE_EXERCISE_ROUTE;
  public static final java.lang.String WRITE_FLOORS_CLIMBED;
  public static final java.lang.String WRITE_HEART_RATE;
  public static final java.lang.String WRITE_HEART_RATE_VARIABILITY;
  public static final java.lang.String WRITE_HEIGHT;
  public static final java.lang.String WRITE_HYDRATION;
  public static final java.lang.String WRITE_INTERMENSTRUAL_BLEEDING;
  public static final java.lang.String WRITE_LEAN_BODY_MASS;
  public static final java.lang.String WRITE_MEDICAL_DATA;
  public static final java.lang.String WRITE_MENSTRUATION;
  public static final java.lang.String WRITE_MINDFULNESS;
  public static final java.lang.String WRITE_NUTRITION;
  public static final java.lang.String WRITE_OVULATION_TEST;
  public static final java.lang.String WRITE_OXYGEN_SATURATION;
  public static final java.lang.String WRITE_PLANNED_EXERCISE;
  public static final java.lang.String WRITE_POWER;
  public static final java.lang.String WRITE_RESPIRATORY_RATE;
  public static final java.lang.String WRITE_RESTING_HEART_RATE;
  public static final java.lang.String WRITE_SEXUAL_ACTIVITY;
  public static final java.lang.String WRITE_SKIN_TEMPERATURE;
  public static final java.lang.String WRITE_SLEEP;
  public static final java.lang.String WRITE_SPEED;
  public static final java.lang.String WRITE_STEPS;
  public static final java.lang.String WRITE_TOTAL_CALORIES_BURNED;
  public static final java.lang.String WRITE_VO2_MAX;
  public static final java.lang.String WRITE_WEIGHT;
  public static final java.lang.String WRITE_WHEELCHAIR_PUSHES;
  android.health.connect.HealthPermissions();
}
### android.health.connect.ReadRecordsRequestUsingFilters$Builder
Compiled from "ReadRecordsRequestUsingFilters.java"
public final class android.health.connect.ReadRecordsRequestUsingFilters$Builder<T extends android.health.connect.datatypes.Record> {
  public android.health.connect.ReadRecordsRequestUsingFilters$Builder(java.lang.Class<T>);
  public android.health.connect.ReadRecordsRequestUsingFilters$Builder<T> addDataOrigins(android.health.connect.datatypes.DataOrigin);
  public android.health.connect.ReadRecordsRequestUsingFilters<T> build();
  public android.health.connect.ReadRecordsRequestUsingFilters$Builder<T> setAscending(boolean);
  public android.health.connect.ReadRecordsRequestUsingFilters$Builder<T> setPageSize(int);
  public android.health.connect.ReadRecordsRequestUsingFilters$Builder<T> setPageToken(long);
  public android.health.connect.ReadRecordsRequestUsingFilters$Builder<T> setTimeRangeFilter(android.health.connect.TimeRangeFilter);
}
### android.health.connect.ReadRecordsResponse
Compiled from "ReadRecordsResponse.java"
public class android.health.connect.ReadRecordsResponse<T extends android.health.connect.datatypes.Record> {
  android.health.connect.ReadRecordsResponse();
  public long getNextPageToken();
  public java.util.List<T> getRecords();
}
### android.health.connect.AggregateRecordsRequest$Builder
Compiled from "AggregateRecordsRequest.java"
public final class android.health.connect.AggregateRecordsRequest$Builder<T> {
  public android.health.connect.AggregateRecordsRequest$Builder(android.health.connect.TimeRangeFilter);
  public android.health.connect.AggregateRecordsRequest$Builder<T> addAggregationType(android.health.connect.datatypes.AggregationType<T>);
  public android.health.connect.AggregateRecordsRequest$Builder<T> addDataOriginsFilter(android.health.connect.datatypes.DataOrigin);
  public android.health.connect.AggregateRecordsRequest<T> build();
}
### android.health.connect.AggregateRecordsResponse
Compiled from "AggregateRecordsResponse.java"
public final class android.health.connect.AggregateRecordsResponse<T> {
  android.health.connect.AggregateRecordsResponse();
  public T get(android.health.connect.datatypes.AggregationType<T>);
  public java.util.Set<android.health.connect.datatypes.DataOrigin> getDataOrigins(android.health.connect.datatypes.AggregationType<T>);
  public java.time.ZoneOffset getZoneOffset(android.health.connect.datatypes.AggregationType<T>);
}
### android.health.connect.TimeInstantRangeFilter$Builder
Compiled from "TimeInstantRangeFilter.java"
public final class android.health.connect.TimeInstantRangeFilter$Builder {
  public android.health.connect.TimeInstantRangeFilter$Builder();
  public android.health.connect.TimeInstantRangeFilter build();
  public android.health.connect.TimeInstantRangeFilter$Builder setEndTime(java.time.Instant);
  public android.health.connect.TimeInstantRangeFilter$Builder setStartTime(java.time.Instant);
}
### android.health.connect.ReadMedicalResourcesInitialRequest$Builder
Compiled from "ReadMedicalResourcesInitialRequest.java"
public final class android.health.connect.ReadMedicalResourcesInitialRequest$Builder {
  public android.health.connect.ReadMedicalResourcesInitialRequest$Builder(android.health.connect.ReadMedicalResourcesInitialRequest);
  public android.health.connect.ReadMedicalResourcesInitialRequest$Builder(android.health.connect.ReadMedicalResourcesInitialRequest$Builder);
  public android.health.connect.ReadMedicalResourcesInitialRequest$Builder(int);
  public android.health.connect.ReadMedicalResourcesInitialRequest$Builder addDataSourceId(java.lang.String);
  public android.health.connect.ReadMedicalResourcesInitialRequest$Builder addDataSourceIds(java.util.Set<java.lang.String>);
  public android.health.connect.ReadMedicalResourcesInitialRequest build();
  public android.health.connect.ReadMedicalResourcesInitialRequest$Builder clearDataSourceIds();
  public android.health.connect.ReadMedicalResourcesInitialRequest$Builder setMedicalResourceType(int);
  public android.health.connect.ReadMedicalResourcesInitialRequest$Builder setPageSize(int);
}
### android.health.connect.ReadMedicalResourcesPageRequest$Builder
Compiled from "ReadMedicalResourcesPageRequest.java"
public final class android.health.connect.ReadMedicalResourcesPageRequest$Builder {
  public android.health.connect.ReadMedicalResourcesPageRequest$Builder(android.health.connect.ReadMedicalResourcesPageRequest);
  public android.health.connect.ReadMedicalResourcesPageRequest$Builder(android.health.connect.ReadMedicalResourcesPageRequest$Builder);
  public android.health.connect.ReadMedicalResourcesPageRequest$Builder(java.lang.String);
  public android.health.connect.ReadMedicalResourcesPageRequest build();
  public android.health.connect.ReadMedicalResourcesPageRequest$Builder setPageSize(int);
  public android.health.connect.ReadMedicalResourcesPageRequest$Builder setPageToken(java.lang.String);
}
### android.health.connect.ReadMedicalResourcesResponse
Compiled from "ReadMedicalResourcesResponse.java"
public final class android.health.connect.ReadMedicalResourcesResponse implements android.os.Parcelable {
  public static final android.os.Parcelable$Creator<android.health.connect.ReadMedicalResourcesResponse> CREATOR;
  public android.health.connect.ReadMedicalResourcesResponse(java.util.List<android.health.connect.datatypes.MedicalResource>, java.lang.String, int);
  public int describeContents();
  public boolean equals(java.lang.Object);
  public java.util.List<android.health.connect.datatypes.MedicalResource> getMedicalResources();
  public java.lang.String getNextPageToken();
  public int getRemainingCount();
  public int hashCode();
  public java.lang.String toString();
  public void writeToParcel(android.os.Parcel, int);
  static {};
}
### android.health.connect.datatypes.MedicalResource
Compiled from "MedicalResource.java"
public final class android.health.connect.datatypes.MedicalResource implements android.os.Parcelable {
  public static final android.os.Parcelable$Creator<android.health.connect.datatypes.MedicalResource> CREATOR;
  public static final int MEDICAL_RESOURCE_TYPE_ALLERGIES_INTOLERANCES;
  public static final int MEDICAL_RESOURCE_TYPE_CONDITIONS;
  public static final int MEDICAL_RESOURCE_TYPE_LABORATORY_RESULTS;
  public static final int MEDICAL_RESOURCE_TYPE_MEDICATIONS;
  public static final int MEDICAL_RESOURCE_TYPE_PERSONAL_DETAILS;
  public static final int MEDICAL_RESOURCE_TYPE_PRACTITIONER_DETAILS;
  public static final int MEDICAL_RESOURCE_TYPE_PREGNANCY;
  public static final int MEDICAL_RESOURCE_TYPE_PROCEDURES;
  public static final int MEDICAL_RESOURCE_TYPE_SOCIAL_HISTORY;
  public static final int MEDICAL_RESOURCE_TYPE_VACCINES;
  public static final int MEDICAL_RESOURCE_TYPE_VISITS;
  public static final int MEDICAL_RESOURCE_TYPE_VITAL_SIGNS;
  android.health.connect.datatypes.MedicalResource();
  public int describeContents();
  public boolean equals(java.lang.Object);
  public java.lang.String getDataSourceId();
  public android.health.connect.datatypes.FhirResource getFhirResource();
  public android.health.connect.datatypes.FhirVersion getFhirVersion();
  public android.health.connect.MedicalResourceId getId();
  public int getType();
  public int hashCode();
  public java.lang.String toString();
  public void writeToParcel(android.os.Parcel, int);
  static {};
}
### android.health.connect.datatypes.FhirResource
Compiled from "FhirResource.java"
public final class android.health.connect.datatypes.FhirResource implements android.os.Parcelable {
  public static final android.os.Parcelable$Creator<android.health.connect.datatypes.FhirResource> CREATOR;
  public static final int FHIR_RESOURCE_TYPE_ALLERGY_INTOLERANCE;
  public static final int FHIR_RESOURCE_TYPE_CONDITION;
  public static final int FHIR_RESOURCE_TYPE_ENCOUNTER;
  public static final int FHIR_RESOURCE_TYPE_IMMUNIZATION;
  public static final int FHIR_RESOURCE_TYPE_LOCATION;
  public static final int FHIR_RESOURCE_TYPE_MEDICATION;
  public static final int FHIR_RESOURCE_TYPE_MEDICATION_REQUEST;
  public static final int FHIR_RESOURCE_TYPE_MEDICATION_STATEMENT;
  public static final int FHIR_RESOURCE_TYPE_OBSERVATION;
  public static final int FHIR_RESOURCE_TYPE_ORGANIZATION;
  public static final int FHIR_RESOURCE_TYPE_PATIENT;
  public static final int FHIR_RESOURCE_TYPE_PRACTITIONER;
  public static final int FHIR_RESOURCE_TYPE_PRACTITIONER_ROLE;
  public static final int FHIR_RESOURCE_TYPE_PROCEDURE;
  android.health.connect.datatypes.FhirResource();
  public int describeContents();
  public boolean equals(java.lang.Object);
  public java.lang.String getData();
  public java.lang.String getId();
  public int getType();
  public int hashCode();
  public java.lang.String toString();
  public void writeToParcel(android.os.Parcel, int);
  static {};
}
### android.health.connect.datatypes.Record
Compiled from "Record.java"
public abstract class android.health.connect.datatypes.Record {
  android.health.connect.datatypes.Record();
  public boolean equals(java.lang.Object);
  public android.health.connect.datatypes.Metadata getMetadata();
  public int hashCode();
}
### android.health.connect.datatypes.Metadata
Compiled from "Metadata.java"
public final class android.health.connect.datatypes.Metadata {
  public static final int RECORDING_METHOD_ACTIVELY_RECORDED;
  public static final int RECORDING_METHOD_AUTOMATICALLY_RECORDED;
  public static final int RECORDING_METHOD_MANUAL_ENTRY;
  public static final int RECORDING_METHOD_UNKNOWN;
  android.health.connect.datatypes.Metadata();
  public boolean equals(java.lang.Object);
  public java.lang.String getClientRecordId();
  public long getClientRecordVersion();
  public android.health.connect.datatypes.DataOrigin getDataOrigin();
  public android.health.connect.datatypes.Device getDevice();
  public java.lang.String getId();
  public java.time.Instant getLastModifiedTime();
  public int getRecordingMethod();
  public int hashCode();
}
### android.health.connect.datatypes.Metadata$Builder
Compiled from "Metadata.java"
public final class android.health.connect.datatypes.Metadata$Builder {
  public android.health.connect.datatypes.Metadata$Builder();
  public android.health.connect.datatypes.Metadata build();
  public android.health.connect.datatypes.Metadata$Builder setClientRecordId(java.lang.String);
  public android.health.connect.datatypes.Metadata$Builder setClientRecordVersion(long);
  public android.health.connect.datatypes.Metadata$Builder setDataOrigin(android.health.connect.datatypes.DataOrigin);
  public android.health.connect.datatypes.Metadata$Builder setDevice(android.health.connect.datatypes.Device);
  public android.health.connect.datatypes.Metadata$Builder setId(java.lang.String);
  public android.health.connect.datatypes.Metadata$Builder setLastModifiedTime(java.time.Instant);
  public android.health.connect.datatypes.Metadata$Builder setRecordingMethod(int);
}
### android.health.connect.datatypes.DataOrigin
Compiled from "DataOrigin.java"
public final class android.health.connect.datatypes.DataOrigin {
  android.health.connect.datatypes.DataOrigin();
  public boolean equals(java.lang.Object);
  public java.lang.String getPackageName();
  public int hashCode();
}
### android.health.connect.datatypes.StepsRecord
Compiled from "StepsRecord.java"
public final class android.health.connect.datatypes.StepsRecord extends android.health.connect.datatypes.IntervalRecord {
  public static final android.health.connect.datatypes.AggregationType<java.lang.Long> STEPS_COUNT_TOTAL;
  android.health.connect.datatypes.StepsRecord();
  public boolean equals(java.lang.Object);
  public long getCount();
  public int hashCode();
  static {};
}
### android.health.connect.datatypes.StepsRecord$Builder
Compiled from "StepsRecord.java"
public final class android.health.connect.datatypes.StepsRecord$Builder {
  public android.health.connect.datatypes.StepsRecord$Builder(android.health.connect.datatypes.Metadata, java.time.Instant, java.time.Instant, long);
  public android.health.connect.datatypes.StepsRecord build();
  public android.health.connect.datatypes.StepsRecord$Builder clearEndZoneOffset();
  public android.health.connect.datatypes.StepsRecord$Builder clearStartZoneOffset();
  public android.health.connect.datatypes.StepsRecord$Builder setEndZoneOffset(java.time.ZoneOffset);
  public android.health.connect.datatypes.StepsRecord$Builder setStartZoneOffset(java.time.ZoneOffset);
}
### android.health.connect.datatypes.DistanceRecord
Compiled from "DistanceRecord.java"
public final class android.health.connect.datatypes.DistanceRecord extends android.health.connect.datatypes.IntervalRecord {
  public static final android.health.connect.datatypes.AggregationType<android.health.connect.datatypes.units.Length> DISTANCE_TOTAL;
  android.health.connect.datatypes.DistanceRecord();
  public boolean equals(java.lang.Object);
  public android.health.connect.datatypes.units.Length getDistance();
  public int hashCode();
  static {};
}
### android.health.connect.datatypes.DistanceRecord$Builder
Compiled from "DistanceRecord.java"
public final class android.health.connect.datatypes.DistanceRecord$Builder {
  public android.health.connect.datatypes.DistanceRecord$Builder(android.health.connect.datatypes.Metadata, java.time.Instant, java.time.Instant, android.health.connect.datatypes.units.Length);
  public android.health.connect.datatypes.DistanceRecord build();
  public android.health.connect.datatypes.DistanceRecord$Builder clearEndZoneOffset();
  public android.health.connect.datatypes.DistanceRecord$Builder clearStartZoneOffset();
  public android.health.connect.datatypes.DistanceRecord$Builder setEndZoneOffset(java.time.ZoneOffset);
  public android.health.connect.datatypes.DistanceRecord$Builder setStartZoneOffset(java.time.ZoneOffset);
}
### android.health.connect.datatypes.HeartRateRecord
Compiled from "HeartRateRecord.java"
public final class android.health.connect.datatypes.HeartRateRecord extends android.health.connect.datatypes.IntervalRecord {
  public static final android.health.connect.datatypes.AggregationType<java.lang.Long> BPM_AVG;
  public static final android.health.connect.datatypes.AggregationType<java.lang.Long> BPM_MAX;
  public static final android.health.connect.datatypes.AggregationType<java.lang.Long> BPM_MIN;
  public static final android.health.connect.datatypes.AggregationType<java.lang.Long> HEART_MEASUREMENTS_COUNT;
  android.health.connect.datatypes.HeartRateRecord();
  public boolean equals(java.lang.Object);
  public java.util.List<android.health.connect.datatypes.HeartRateRecord$HeartRateSample> getSamples();
  public int hashCode();
  static {};
}
### android.health.connect.datatypes.HeartRateRecord$Builder
Compiled from "HeartRateRecord.java"
public final class android.health.connect.datatypes.HeartRateRecord$Builder {
  public android.health.connect.datatypes.HeartRateRecord$Builder(android.health.connect.datatypes.Metadata, java.time.Instant, java.time.Instant, java.util.List<android.health.connect.datatypes.HeartRateRecord$HeartRateSample>);
  public android.health.connect.datatypes.HeartRateRecord build();
  public android.health.connect.datatypes.HeartRateRecord$Builder clearEndZoneOffset();
  public android.health.connect.datatypes.HeartRateRecord$Builder clearStartZoneOffset();
  public android.health.connect.datatypes.HeartRateRecord$Builder setEndZoneOffset(java.time.ZoneOffset);
  public android.health.connect.datatypes.HeartRateRecord$Builder setStartZoneOffset(java.time.ZoneOffset);
}
### android.health.connect.datatypes.HeartRateRecord$HeartRateSample
Compiled from "HeartRateRecord.java"
public final class android.health.connect.datatypes.HeartRateRecord$HeartRateSample {
  public android.health.connect.datatypes.HeartRateRecord$HeartRateSample(long, java.time.Instant);
  public boolean equals(java.lang.Object);
  public long getBeatsPerMinute();
  public java.time.Instant getTime();
  public int hashCode();
}
### android.health.connect.datatypes.RestingHeartRateRecord
Compiled from "RestingHeartRateRecord.java"
public final class android.health.connect.datatypes.RestingHeartRateRecord extends android.health.connect.datatypes.InstantRecord {
  public static final android.health.connect.datatypes.AggregationType<java.lang.Long> BPM_AVG;
  public static final android.health.connect.datatypes.AggregationType<java.lang.Long> BPM_MAX;
  public static final android.health.connect.datatypes.AggregationType<java.lang.Long> BPM_MIN;
  android.health.connect.datatypes.RestingHeartRateRecord();
  public boolean equals(java.lang.Object);
  public long getBeatsPerMinute();
  public int hashCode();
  static {};
}
### android.health.connect.datatypes.RestingHeartRateRecord$Builder
Compiled from "RestingHeartRateRecord.java"
public final class android.health.connect.datatypes.RestingHeartRateRecord$Builder {
  public android.health.connect.datatypes.RestingHeartRateRecord$Builder(android.health.connect.datatypes.Metadata, java.time.Instant, long);
  public android.health.connect.datatypes.RestingHeartRateRecord build();
  public android.health.connect.datatypes.RestingHeartRateRecord$Builder clearZoneOffset();
  public android.health.connect.datatypes.RestingHeartRateRecord$Builder setZoneOffset(java.time.ZoneOffset);
}
### android.health.connect.datatypes.OxygenSaturationRecord
Compiled from "OxygenSaturationRecord.java"
public final class android.health.connect.datatypes.OxygenSaturationRecord extends android.health.connect.datatypes.InstantRecord {
  android.health.connect.datatypes.OxygenSaturationRecord();
  public boolean equals(java.lang.Object);
  public android.health.connect.datatypes.units.Percentage getPercentage();
  public int hashCode();
}
### android.health.connect.datatypes.OxygenSaturationRecord$Builder
Compiled from "OxygenSaturationRecord.java"
public final class android.health.connect.datatypes.OxygenSaturationRecord$Builder {
  public android.health.connect.datatypes.OxygenSaturationRecord$Builder(android.health.connect.datatypes.Metadata, java.time.Instant, android.health.connect.datatypes.units.Percentage);
  public android.health.connect.datatypes.OxygenSaturationRecord build();
  public android.health.connect.datatypes.OxygenSaturationRecord$Builder clearZoneOffset();
  public android.health.connect.datatypes.OxygenSaturationRecord$Builder setZoneOffset(java.time.ZoneOffset);
}
### android.health.connect.datatypes.RespiratoryRateRecord
Compiled from "RespiratoryRateRecord.java"
public final class android.health.connect.datatypes.RespiratoryRateRecord extends android.health.connect.datatypes.InstantRecord {
  android.health.connect.datatypes.RespiratoryRateRecord();
  public boolean equals(java.lang.Object);
  public double getRate();
  public int hashCode();
}
### android.health.connect.datatypes.RespiratoryRateRecord$Builder
Compiled from "RespiratoryRateRecord.java"
public final class android.health.connect.datatypes.RespiratoryRateRecord$Builder {
  public android.health.connect.datatypes.RespiratoryRateRecord$Builder(android.health.connect.datatypes.Metadata, java.time.Instant, double);
  public android.health.connect.datatypes.RespiratoryRateRecord build();
  public android.health.connect.datatypes.RespiratoryRateRecord$Builder clearZoneOffset();
  public android.health.connect.datatypes.RespiratoryRateRecord$Builder setZoneOffset(java.time.ZoneOffset);
}
### android.health.connect.datatypes.SleepSessionRecord
Compiled from "SleepSessionRecord.java"
public final class android.health.connect.datatypes.SleepSessionRecord extends android.health.connect.datatypes.IntervalRecord {
  public static final android.health.connect.datatypes.AggregationType<java.lang.Long> SLEEP_DURATION_TOTAL;
  android.health.connect.datatypes.SleepSessionRecord();
  public boolean equals(java.lang.Object);
  public java.lang.CharSequence getNotes();
  public java.util.List<android.health.connect.datatypes.SleepSessionRecord$Stage> getStages();
  public java.lang.CharSequence getTitle();
  public int hashCode();
  static {};
}
### android.health.connect.datatypes.SleepSessionRecord$Builder
Compiled from "SleepSessionRecord.java"
public final class android.health.connect.datatypes.SleepSessionRecord$Builder {
  public android.health.connect.datatypes.SleepSessionRecord$Builder(android.health.connect.datatypes.Metadata, java.time.Instant, java.time.Instant);
  public android.health.connect.datatypes.SleepSessionRecord build();
  public android.health.connect.datatypes.SleepSessionRecord$Builder clearEndZoneOffset();
  public android.health.connect.datatypes.SleepSessionRecord$Builder clearStartZoneOffset();
  public android.health.connect.datatypes.SleepSessionRecord$Builder setEndZoneOffset(java.time.ZoneOffset);
  public android.health.connect.datatypes.SleepSessionRecord$Builder setNotes(java.lang.CharSequence);
  public android.health.connect.datatypes.SleepSessionRecord$Builder setStages(java.util.List<android.health.connect.datatypes.SleepSessionRecord$Stage>);
  public android.health.connect.datatypes.SleepSessionRecord$Builder setStartZoneOffset(java.time.ZoneOffset);
  public android.health.connect.datatypes.SleepSessionRecord$Builder setTitle(java.lang.CharSequence);
}
### android.health.connect.datatypes.SleepSessionRecord$Stage
Compiled from "SleepSessionRecord.java"
public class android.health.connect.datatypes.SleepSessionRecord$Stage {
  public android.health.connect.datatypes.SleepSessionRecord$Stage(java.time.Instant, java.time.Instant, int);
  public boolean equals(java.lang.Object);
  public java.time.Instant getEndTime();
  public java.time.Instant getStartTime();
  public int getType();
  public int hashCode();
}
### android.health.connect.datatypes.SleepSessionRecord$StageType
Compiled from "SleepSessionRecord.java"
public final class android.health.connect.datatypes.SleepSessionRecord$StageType {
  public static final int STAGE_TYPE_AWAKE;
  public static final int STAGE_TYPE_AWAKE_IN_BED;
  public static final int STAGE_TYPE_AWAKE_OUT_OF_BED;
  public static final int STAGE_TYPE_SLEEPING;
  public static final int STAGE_TYPE_SLEEPING_DEEP;
  public static final int STAGE_TYPE_SLEEPING_LIGHT;
  public static final int STAGE_TYPE_SLEEPING_REM;
  public static final int STAGE_TYPE_UNKNOWN;
  android.health.connect.datatypes.SleepSessionRecord$StageType();
}
### android.health.connect.datatypes.Vo2MaxRecord
Compiled from "Vo2MaxRecord.java"
public final class android.health.connect.datatypes.Vo2MaxRecord extends android.health.connect.datatypes.InstantRecord {
  android.health.connect.datatypes.Vo2MaxRecord();
  public boolean equals(java.lang.Object);
  public int getMeasurementMethod();
  public double getVo2MillilitersPerMinuteKilogram();
  public int hashCode();
}
### android.health.connect.datatypes.Vo2MaxRecord$Builder
Compiled from "Vo2MaxRecord.java"
public final class android.health.connect.datatypes.Vo2MaxRecord$Builder {
  public android.health.connect.datatypes.Vo2MaxRecord$Builder(android.health.connect.datatypes.Metadata, java.time.Instant, int, double);
  public android.health.connect.datatypes.Vo2MaxRecord build();
  public android.health.connect.datatypes.Vo2MaxRecord$Builder clearZoneOffset();
  public android.health.connect.datatypes.Vo2MaxRecord$Builder setZoneOffset(java.time.ZoneOffset);
}
### android.health.connect.datatypes.units.Length
Compiled from "Length.java"
public final class android.health.connect.datatypes.units.Length implements java.lang.Comparable<android.health.connect.datatypes.units.Length> {
  android.health.connect.datatypes.units.Length();
  public int compareTo(android.health.connect.datatypes.units.Length);
  public boolean equals(java.lang.Object);
  public static android.health.connect.datatypes.units.Length fromMeters(double);
  public double getInMeters();
  public int hashCode();
  public java.lang.String toString();
  public int compareTo(java.lang.Object);
}
### android.health.connect.datatypes.units.Percentage
Compiled from "Percentage.java"
public final class android.health.connect.datatypes.units.Percentage implements java.lang.Comparable<android.health.connect.datatypes.units.Percentage> {
  android.health.connect.datatypes.units.Percentage();
  public int compareTo(android.health.connect.datatypes.units.Percentage);
  public boolean equals(java.lang.Object);
  public static android.health.connect.datatypes.units.Percentage fromValue(double);
  public double getValue();
  public int hashCode();
  public java.lang.String toString();
  public int compareTo(java.lang.Object);
}
25850:	<class name="android/health/connect/datatypes/MedicalResource" module="framework-healthfitness" since="36" sdks="34:16,35:16,36:16,0:36">
24779:		<field name="READ_HEALTH_DATA_IN_BACKGROUND" since="35" sdks="34:13,35:13,0:35"/>

## Extra dumps (inherited getters)
- InstantRecord: `public java.time.Instant getTime()` (RestingHeartRate, OxygenSaturation, RespiratoryRate, Vo2Max extend InstantRecord)
- IntervalRecord: `public java.time.Instant getStartTime()`, `public java.time.Instant getEndTime()` (Steps, Distance, HeartRate, SleepSession extend IntervalRecord)
- Vo2MaxRecord$Vo2MaxMeasurementMethod: `MEASUREMENT_METHOD_OTHER` exists (used by the seeder)
- Metadata$Builder: `setRecordingMethod(int)` exists; `Metadata.RECORDING_METHOD_MANUAL_ENTRY` exists (used by the seeder)
- SleepSessionRecord$Stage: constructor `(Instant, Instant, int)`; SleepSessionRecord$Builder has `setStages(List<Stage>)`
- HeartRateRecord$HeartRateSample: constructor `(long, Instant)`

## Checked
1. OK
2. OK
3. OK
4. OK
5. DIFFERS: `HealthConnectManager.ACTION_MANAGE_HEALTH_PERMISSIONS` exists (public static final String). `HealthConnectManager.ACTION_HEALTH_HOME_SETTINGS` does NOT exist in the android-36 stub (it is a hidden/system API). The app uses the literal action string "android.health.connect.action.HEALTH_HOME_SETTINGS" as a fallback, and catches ActivityNotFoundException a second time.
6. OK (`public long getNextPageToken()`)
7. OK (`public java.lang.String getNextPageToken()`)
8. OK (`AggregationType<Long> STEPS_COUNT_TOTAL`, `AggregationType<Length> DISTANCE_TOTAL`, `T get(AggregationType<T>)`, `Set<DataOrigin> getDataOrigins(AggregationType<T>)`)
9. OK (getTime/getStartTime/getEndTime are inherited from InstantRecord/IntervalRecord; `getBeatsPerMinute()` returns long)
10. OK
11. OK (`MEDICAL_RESOURCE_TYPE_MEDICATIONS`, `getFhirResource().getData()`; api-versions.xml shows MedicalResource since="36")

FHIR_ENABLED=true

## v2 javap dump (android-36 android.jar)
### android.health.connect.datatypes.WeightRecord
Compiled from "WeightRecord.java"
public final class android.health.connect.datatypes.WeightRecord extends android.health.connect.datatypes.InstantRecord {
  public static final android.health.connect.datatypes.AggregationType<android.health.connect.datatypes.units.Mass> WEIGHT_AVG;
  public static final android.health.connect.datatypes.AggregationType<android.health.connect.datatypes.units.Mass> WEIGHT_MAX;
  public static final android.health.connect.datatypes.AggregationType<android.health.connect.datatypes.units.Mass> WEIGHT_MIN;
  android.health.connect.datatypes.WeightRecord();
  public boolean equals(java.lang.Object);
  public android.health.connect.datatypes.units.Mass getWeight();
  public int hashCode();
  static {};
}
### android.health.connect.datatypes.WeightRecord$Builder
Compiled from "WeightRecord.java"
public final class android.health.connect.datatypes.WeightRecord$Builder {
  public android.health.connect.datatypes.WeightRecord$Builder(android.health.connect.datatypes.Metadata, java.time.Instant, android.health.connect.datatypes.units.Mass);
  public android.health.connect.datatypes.WeightRecord build();
  public android.health.connect.datatypes.WeightRecord$Builder clearZoneOffset();
  public android.health.connect.datatypes.WeightRecord$Builder setZoneOffset(java.time.ZoneOffset);
}
### android.health.connect.datatypes.BloodPressureRecord
Compiled from "BloodPressureRecord.java"
public final class android.health.connect.datatypes.BloodPressureRecord extends android.health.connect.datatypes.InstantRecord {
  public static final android.health.connect.datatypes.AggregationType<android.health.connect.datatypes.units.Pressure> DIASTOLIC_AVG;
  public static final android.health.connect.datatypes.AggregationType<android.health.connect.datatypes.units.Pressure> DIASTOLIC_MAX;
  public static final android.health.connect.datatypes.AggregationType<android.health.connect.datatypes.units.Pressure> DIASTOLIC_MIN;
  public static final android.health.connect.datatypes.AggregationType<android.health.connect.datatypes.units.Pressure> SYSTOLIC_AVG;
  public static final android.health.connect.datatypes.AggregationType<android.health.connect.datatypes.units.Pressure> SYSTOLIC_MAX;
  public static final android.health.connect.datatypes.AggregationType<android.health.connect.datatypes.units.Pressure> SYSTOLIC_MIN;
  android.health.connect.datatypes.BloodPressureRecord();
  public boolean equals(java.lang.Object);
  public int getBodyPosition();
  public android.health.connect.datatypes.units.Pressure getDiastolic();
  public int getMeasurementLocation();
  public android.health.connect.datatypes.units.Pressure getSystolic();
  public int hashCode();
  static {};
}
### android.health.connect.datatypes.BloodPressureRecord$Builder
Compiled from "BloodPressureRecord.java"
public final class android.health.connect.datatypes.BloodPressureRecord$Builder {
  public android.health.connect.datatypes.BloodPressureRecord$Builder(android.health.connect.datatypes.Metadata, java.time.Instant, int, android.health.connect.datatypes.units.Pressure, android.health.connect.datatypes.units.Pressure, int);
  public android.health.connect.datatypes.BloodPressureRecord build();
  public android.health.connect.datatypes.BloodPressureRecord$Builder clearZoneOffset();
  public android.health.connect.datatypes.BloodPressureRecord$Builder setZoneOffset(java.time.ZoneOffset);
}
### android.health.connect.datatypes.BloodPressureRecord$BloodPressureMeasurementLocation
Compiled from "BloodPressureRecord.java"
public final class android.health.connect.datatypes.BloodPressureRecord$BloodPressureMeasurementLocation {
  public static final int BLOOD_PRESSURE_MEASUREMENT_LOCATION_LEFT_UPPER_ARM;
  public static final int BLOOD_PRESSURE_MEASUREMENT_LOCATION_LEFT_WRIST;
  public static final int BLOOD_PRESSURE_MEASUREMENT_LOCATION_RIGHT_UPPER_ARM;
  public static final int BLOOD_PRESSURE_MEASUREMENT_LOCATION_RIGHT_WRIST;
  public static final int BLOOD_PRESSURE_MEASUREMENT_LOCATION_UNKNOWN;
  android.health.connect.datatypes.BloodPressureRecord$BloodPressureMeasurementLocation();
}
### android.health.connect.datatypes.BloodPressureRecord$BodyPosition
Compiled from "BloodPressureRecord.java"
public final class android.health.connect.datatypes.BloodPressureRecord$BodyPosition {
  public static final int BODY_POSITION_LYING_DOWN;
  public static final int BODY_POSITION_RECLINING;
  public static final int BODY_POSITION_SITTING_DOWN;
  public static final int BODY_POSITION_STANDING_UP;
  public static final int BODY_POSITION_UNKNOWN;
  android.health.connect.datatypes.BloodPressureRecord$BodyPosition();
}
### android.health.connect.datatypes.units.Mass
Compiled from "Mass.java"
public final class android.health.connect.datatypes.units.Mass implements java.lang.Comparable<android.health.connect.datatypes.units.Mass> {
  android.health.connect.datatypes.units.Mass();
  public int compareTo(android.health.connect.datatypes.units.Mass);
  public boolean equals(java.lang.Object);
  public static android.health.connect.datatypes.units.Mass fromGrams(double);
  public double getInGrams();
  public int hashCode();
  public java.lang.String toString();
  public int compareTo(java.lang.Object);
}
### android.health.connect.datatypes.units.Pressure
Compiled from "Pressure.java"
public final class android.health.connect.datatypes.units.Pressure implements java.lang.Comparable<android.health.connect.datatypes.units.Pressure> {
  android.health.connect.datatypes.units.Pressure();
  public int compareTo(android.health.connect.datatypes.units.Pressure);
  public boolean equals(java.lang.Object);
  public static android.health.connect.datatypes.units.Pressure fromMillimetersOfMercury(double);
  public double getInMillimetersOfMercury();
  public int hashCode();
  public java.lang.String toString();
  public int compareTo(java.lang.Object);
}
### android.health.connect.datatypes.InstantRecord
Compiled from "InstantRecord.java"
public abstract class android.health.connect.datatypes.InstantRecord extends android.health.connect.datatypes.Record {
  android.health.connect.datatypes.InstantRecord();
  public boolean equals(java.lang.Object);
  public java.time.Instant getTime();
  public java.time.ZoneOffset getZoneOffset();
  public int hashCode();
}
### android.health.connect.datatypes.IntervalRecord
Compiled from "IntervalRecord.java"
public abstract class android.health.connect.datatypes.IntervalRecord extends android.health.connect.datatypes.Record {
  android.health.connect.datatypes.IntervalRecord();
  public boolean equals(java.lang.Object);
  public java.time.Instant getEndTime();
  public java.time.ZoneOffset getEndZoneOffset();
  public java.time.Instant getStartTime();
  public java.time.ZoneOffset getStartZoneOffset();
  public int hashCode();
}
### android.health.connect.ReadRecordsRequestUsingFilters$Builder
Compiled from "ReadRecordsRequestUsingFilters.java"
public final class android.health.connect.ReadRecordsRequestUsingFilters$Builder<T extends android.health.connect.datatypes.Record> {
  public android.health.connect.ReadRecordsRequestUsingFilters$Builder(java.lang.Class<T>);
  public android.health.connect.ReadRecordsRequestUsingFilters$Builder<T> addDataOrigins(android.health.connect.datatypes.DataOrigin);
  public android.health.connect.ReadRecordsRequestUsingFilters<T> build();
  public android.health.connect.ReadRecordsRequestUsingFilters$Builder<T> setAscending(boolean);
  public android.health.connect.ReadRecordsRequestUsingFilters$Builder<T> setPageSize(int);
  public android.health.connect.ReadRecordsRequestUsingFilters$Builder<T> setPageToken(long);
  public android.health.connect.ReadRecordsRequestUsingFilters$Builder<T> setTimeRangeFilter(android.health.connect.TimeRangeFilter);
}
### android.speech.SpeechRecognizer
Compiled from "SpeechRecognizer.java"
public class android.speech.SpeechRecognizer {
  public static final java.lang.String CONFIDENCE_SCORES;
  public static final java.lang.String DETECTED_LANGUAGE;
  public static final int ERROR_AUDIO;
  public static final int ERROR_CANNOT_CHECK_SUPPORT;
  public static final int ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS;
  public static final int ERROR_CLIENT;
  public static final int ERROR_INSUFFICIENT_PERMISSIONS;
  public static final int ERROR_LANGUAGE_NOT_SUPPORTED;
  public static final int ERROR_LANGUAGE_UNAVAILABLE;
  public static final int ERROR_NETWORK;
  public static final int ERROR_NETWORK_TIMEOUT;
  public static final int ERROR_NO_MATCH;
  public static final int ERROR_RECOGNIZER_BUSY;
  public static final int ERROR_SERVER;
  public static final int ERROR_SERVER_DISCONNECTED;
  public static final int ERROR_SPEECH_TIMEOUT;
  public static final int ERROR_TOO_MANY_REQUESTS;
  public static final java.lang.String LANGUAGE_DETECTION_CONFIDENCE_LEVEL;
  public static final int LANGUAGE_DETECTION_CONFIDENCE_LEVEL_CONFIDENT;
  public static final int LANGUAGE_DETECTION_CONFIDENCE_LEVEL_HIGHLY_CONFIDENT;
  public static final int LANGUAGE_DETECTION_CONFIDENCE_LEVEL_NOT_CONFIDENT;
  public static final int LANGUAGE_DETECTION_CONFIDENCE_LEVEL_UNKNOWN;
  public static final java.lang.String LANGUAGE_SWITCH_RESULT;
  public static final int LANGUAGE_SWITCH_RESULT_FAILED;
  public static final int LANGUAGE_SWITCH_RESULT_NOT_ATTEMPTED;
  public static final int LANGUAGE_SWITCH_RESULT_SKIPPED_NO_MODEL;
  public static final int LANGUAGE_SWITCH_RESULT_SUCCEEDED;
  public static final java.lang.String RECOGNITION_PARTS;
  public static final java.lang.String RESULTS_ALTERNATIVES;
  public static final java.lang.String RESULTS_RECOGNITION;
  public static final java.lang.String TOP_LOCALE_ALTERNATIVES;
  android.speech.SpeechRecognizer();
  public void cancel();
  public void checkRecognitionSupport(android.content.Intent, java.util.concurrent.Executor, android.speech.RecognitionSupportCallback);
  public static android.speech.SpeechRecognizer createOnDeviceSpeechRecognizer(android.content.Context);
  public static android.speech.SpeechRecognizer createSpeechRecognizer(android.content.Context);
  public static android.speech.SpeechRecognizer createSpeechRecognizer(android.content.Context, android.content.ComponentName);
  public void destroy();
  public static boolean isOnDeviceRecognitionAvailable(android.content.Context);
  public static boolean isRecognitionAvailable(android.content.Context);
  public void setRecognitionListener(android.speech.RecognitionListener);
  public void startListening(android.content.Intent);
  public void stopListening();
  public void triggerModelDownload(android.content.Intent);
  public void triggerModelDownload(android.content.Intent, java.util.concurrent.Executor, android.speech.ModelDownloadListener);
}
### android.speech.RecognitionListener
Compiled from "RecognitionListener.java"
public interface android.speech.RecognitionListener {
  public abstract void onBeginningOfSpeech();
  public abstract void onBufferReceived(byte[]);
  public default void onEndOfSegmentedSession();
  public abstract void onEndOfSpeech();
  public abstract void onError(int);
  public abstract void onEvent(int, android.os.Bundle);
  public default void onLanguageDetection(android.os.Bundle);
  public abstract void onPartialResults(android.os.Bundle);
  public abstract void onReadyForSpeech(android.os.Bundle);
  public abstract void onResults(android.os.Bundle);
  public abstract void onRmsChanged(float);
  public default void onSegmentResults(android.os.Bundle);
}
### android.speech.RecognizerIntent
Compiled from "RecognizerIntent.java"
public class android.speech.RecognizerIntent {
  public static final java.lang.String ACTION_GET_LANGUAGE_DETAILS;
  public static final java.lang.String ACTION_RECOGNIZE_SPEECH;
  public static final java.lang.String ACTION_VOICE_SEARCH_HANDS_FREE;
  public static final java.lang.String ACTION_WEB_SEARCH;
  public static final java.lang.String DETAILS_META_DATA;
  public static final java.lang.String EXTRA_AUDIO_INJECT_SOURCE;
  public static final java.lang.String EXTRA_AUDIO_SOURCE;
  public static final java.lang.String EXTRA_AUDIO_SOURCE_CHANNEL_COUNT;
  public static final java.lang.String EXTRA_AUDIO_SOURCE_ENCODING;
  public static final java.lang.String EXTRA_AUDIO_SOURCE_SAMPLING_RATE;
  public static final java.lang.String EXTRA_BIASING_STRINGS;
  public static final java.lang.String EXTRA_CALLING_PACKAGE;
  public static final java.lang.String EXTRA_CONFIDENCE_SCORES;
  public static final java.lang.String EXTRA_ENABLE_BIASING_DEVICE_CONTEXT;
  public static final java.lang.String EXTRA_ENABLE_FORMATTING;
  public static final java.lang.String EXTRA_ENABLE_LANGUAGE_DETECTION;
  public static final java.lang.String EXTRA_ENABLE_LANGUAGE_SWITCH;
  public static final java.lang.String EXTRA_HIDE_PARTIAL_TRAILING_PUNCTUATION;
  public static final java.lang.String EXTRA_LANGUAGE;
  public static final java.lang.String EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES;
  public static final java.lang.String EXTRA_LANGUAGE_MODEL;
  public static final java.lang.String EXTRA_LANGUAGE_PREFERENCE;
  public static final java.lang.String EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES;
  public static final java.lang.String EXTRA_LANGUAGE_SWITCH_INITIAL_ACTIVE_DURATION_TIME_MILLIS;
  public static final java.lang.String EXTRA_LANGUAGE_SWITCH_MAX_SWITCHES;
  public static final java.lang.String EXTRA_MASK_OFFENSIVE_WORDS;
  public static final java.lang.String EXTRA_MAX_RESULTS;
  public static final java.lang.String EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE;
  public static final java.lang.String EXTRA_ORIGIN;
  public static final java.lang.String EXTRA_PARTIAL_RESULTS;
  public static final java.lang.String EXTRA_PREFER_OFFLINE;
  public static final java.lang.String EXTRA_PROMPT;
  public static final java.lang.String EXTRA_REQUEST_WORD_CONFIDENCE;
  public static final java.lang.String EXTRA_REQUEST_WORD_TIMING;
  public static final java.lang.String EXTRA_RESULTS;
  public static final java.lang.String EXTRA_RESULTS_PENDINGINTENT;
  public static final java.lang.String EXTRA_RESULTS_PENDINGINTENT_BUNDLE;
  public static final java.lang.String EXTRA_SECURE;
  public static final java.lang.String EXTRA_SEGMENTED_SESSION;
  public static final java.lang.String EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS;
  public static final java.lang.String EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS;
  public static final java.lang.String EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS;
  public static final java.lang.String EXTRA_SUPPORTED_LANGUAGES;
  public static final java.lang.String EXTRA_WEB_SEARCH_ONLY;
  public static final java.lang.String FORMATTING_OPTIMIZE_LATENCY;
  public static final java.lang.String FORMATTING_OPTIMIZE_QUALITY;
  public static final java.lang.String LANGUAGE_MODEL_FREE_FORM;
  public static final java.lang.String LANGUAGE_MODEL_WEB_SEARCH;
  public static final java.lang.String LANGUAGE_SWITCH_BALANCED;
  public static final java.lang.String LANGUAGE_SWITCH_HIGH_PRECISION;
  public static final java.lang.String LANGUAGE_SWITCH_QUICK_RESPONSE;
  public static final int RESULT_AUDIO_ERROR;
  public static final int RESULT_CLIENT_ERROR;
  public static final int RESULT_NETWORK_ERROR;
  public static final int RESULT_NO_MATCH;
  public static final int RESULT_SERVER_ERROR;
  android.speech.RecognizerIntent();
  public static final android.content.Intent getVoiceDetailsIntent(android.content.Context);
}
### android.speech.RecognitionSupport
Compiled from "RecognitionSupport.java"
public final class android.speech.RecognitionSupport implements android.os.Parcelable {
  public static final android.os.Parcelable$Creator<android.speech.RecognitionSupport> CREATOR;
  android.speech.RecognitionSupport();
  public int describeContents();
  public boolean equals(java.lang.Object);
  public java.util.List<java.lang.String> getInstalledOnDeviceLanguages();
  public java.util.List<java.lang.String> getOnlineLanguages();
  public java.util.List<java.lang.String> getPendingOnDeviceLanguages();
  public java.util.List<java.lang.String> getSupportedOnDeviceLanguages();
  public int hashCode();
  public java.lang.String toString();
  public void writeToParcel(android.os.Parcel, int);
  static {};
}
### android.speech.RecognitionSupportCallback
Compiled from "RecognitionSupportCallback.java"
public interface android.speech.RecognitionSupportCallback {
  public abstract void onError(int);
  public abstract void onSupportResult(android.speech.RecognitionSupport);
}
### android.speech.tts.TextToSpeech
Compiled from "TextToSpeech.java"
public class android.speech.tts.TextToSpeech {
  public static final java.lang.String ACTION_TTS_QUEUE_PROCESSING_COMPLETED;
  public static final int ERROR;
  public static final int ERROR_INVALID_REQUEST;
  public static final int ERROR_NETWORK;
  public static final int ERROR_NETWORK_TIMEOUT;
  public static final int ERROR_NOT_INSTALLED_YET;
  public static final int ERROR_OUTPUT;
  public static final int ERROR_SERVICE;
  public static final int ERROR_SYNTHESIS;
  public static final int LANG_AVAILABLE;
  public static final int LANG_COUNTRY_AVAILABLE;
  public static final int LANG_COUNTRY_VAR_AVAILABLE;
  public static final int LANG_MISSING_DATA;
  public static final int LANG_NOT_SUPPORTED;
  public static final int QUEUE_ADD;
  public static final int QUEUE_FLUSH;
  public static final int STOPPED;
  public static final int SUCCESS;
  public android.speech.tts.TextToSpeech(android.content.Context, android.speech.tts.TextToSpeech$OnInitListener);
  public android.speech.tts.TextToSpeech(android.content.Context, android.speech.tts.TextToSpeech$OnInitListener, java.lang.String);
  public int addEarcon(java.lang.String, android.net.Uri);
  public int addEarcon(java.lang.String, java.io.File);
  public int addEarcon(java.lang.String, java.lang.String);
  public int addEarcon(java.lang.String, java.lang.String, int);
  public int addSpeech(java.lang.CharSequence, android.net.Uri);
  public int addSpeech(java.lang.CharSequence, java.io.File);
  public int addSpeech(java.lang.CharSequence, java.lang.String, int);
  public int addSpeech(java.lang.String, java.lang.String);
  public int addSpeech(java.lang.String, java.lang.String, int);
  public boolean areDefaultsEnforced();
  public java.util.Set<java.util.Locale> getAvailableLanguages();
  public java.lang.String getDefaultEngine();
  public java.util.Locale getDefaultLanguage();
  public android.speech.tts.Voice getDefaultVoice();
  public java.util.List<android.speech.tts.TextToSpeech$EngineInfo> getEngines();
  public java.util.Set<java.lang.String> getFeatures(java.util.Locale);
  public java.util.Locale getLanguage();
  public static int getMaxSpeechInputLength();
  public android.speech.tts.Voice getVoice();
  public java.util.Set<android.speech.tts.Voice> getVoices();
  public int isLanguageAvailable(java.util.Locale);
  public boolean isSpeaking();
  public int playEarcon(java.lang.String, int, android.os.Bundle, java.lang.String);
  public int playEarcon(java.lang.String, int, java.util.HashMap<java.lang.String, java.lang.String>);
  public int playSilence(long, int, java.util.HashMap<java.lang.String, java.lang.String>);
  public int playSilentUtterance(long, int, java.lang.String);
  public int setAudioAttributes(android.media.AudioAttributes);
  public int setEngineByPackageName(java.lang.String);
  public int setLanguage(java.util.Locale);
  public int setOnUtteranceCompletedListener(android.speech.tts.TextToSpeech$OnUtteranceCompletedListener);
  public int setOnUtteranceProgressListener(android.speech.tts.UtteranceProgressListener);
  public int setPitch(float);
  public int setSpeechRate(float);
  public int setVoice(android.speech.tts.Voice);
  public void shutdown();
  public int speak(java.lang.CharSequence, int, android.os.Bundle, java.lang.String);
  public int speak(java.lang.String, int, java.util.HashMap<java.lang.String, java.lang.String>);
  public int stop();
  public int synthesizeToFile(java.lang.CharSequence, android.os.Bundle, android.os.ParcelFileDescriptor, java.lang.String);
  public int synthesizeToFile(java.lang.CharSequence, android.os.Bundle, java.io.File, java.lang.String);
  public int synthesizeToFile(java.lang.String, java.util.HashMap<java.lang.String, java.lang.String>, java.lang.String);
}
### android.speech.tts.Voice
Compiled from "Voice.java"
public class android.speech.tts.Voice implements android.os.Parcelable {
  public static final android.os.Parcelable$Creator<android.speech.tts.Voice> CREATOR;
  public static final int LATENCY_HIGH;
  public static final int LATENCY_LOW;
  public static final int LATENCY_NORMAL;
  public static final int LATENCY_VERY_HIGH;
  public static final int LATENCY_VERY_LOW;
  public static final int QUALITY_HIGH;
  public static final int QUALITY_LOW;
  public static final int QUALITY_NORMAL;
  public static final int QUALITY_VERY_HIGH;
  public static final int QUALITY_VERY_LOW;
  public android.speech.tts.Voice(java.lang.String, java.util.Locale, int, int, boolean, java.util.Set<java.lang.String>);
  public int describeContents();
  public boolean equals(java.lang.Object);
  public java.util.Set<java.lang.String> getFeatures();
  public int getLatency();
  public java.util.Locale getLocale();
  public java.lang.String getName();
  public int getQuality();
  public int hashCode();
  public boolean isNetworkConnectionRequired();
  public java.lang.String toString();
  public void writeToParcel(android.os.Parcel, int);
  static {};
}
### android.speech.tts.UtteranceProgressListener
Compiled from "UtteranceProgressListener.java"
public abstract class android.speech.tts.UtteranceProgressListener {
  public android.speech.tts.UtteranceProgressListener();
  public void onAudioAvailable(java.lang.String, byte[]);
  public void onBeginSynthesis(java.lang.String, int, int, int);
  public abstract void onDone(java.lang.String);
  public abstract void onError(java.lang.String);
  public void onError(java.lang.String, int);
  public void onRangeStart(java.lang.String, int, int, int);
  public abstract void onStart(java.lang.String);
  public void onStop(java.lang.String, boolean);
}
### android.widget.RemoteViews
Compiled from "RemoteViews.java"
public class android.widget.RemoteViews implements android.view.LayoutInflater$Filter,android.os.Parcelable {
  public static final android.os.Parcelable$Creator<android.widget.RemoteViews> CREATOR;
  public static final java.lang.String EXTRA_CHECKED;
  public static final java.lang.String EXTRA_SHARED_ELEMENT_BOUNDS;
  public static final int MARGIN_BOTTOM;
  public static final int MARGIN_END;
  public static final int MARGIN_LEFT;
  public static final int MARGIN_RIGHT;
  public static final int MARGIN_START;
  public static final int MARGIN_TOP;
  public android.widget.RemoteViews(android.os.Parcel);
  public android.widget.RemoteViews(android.widget.RemoteViews);
  public android.widget.RemoteViews(android.widget.RemoteViews, android.widget.RemoteViews);
  public android.widget.RemoteViews(android.widget.RemoteViews$DrawInstructions);
  public android.widget.RemoteViews(java.lang.String, int);
  public android.widget.RemoteViews(java.lang.String, int, int);
  public android.widget.RemoteViews(java.util.Map<android.util.SizeF, android.widget.RemoteViews>);
  public void addStableView(int, android.widget.RemoteViews, int);
  public void addView(int, android.widget.RemoteViews);
  public android.view.View apply(android.content.Context, android.view.ViewGroup);
  public android.widget.RemoteViews clone();
  public int describeContents();
  public int getLayoutId();
  public java.lang.String getPackage();
  public int getViewId();
  public boolean onLoadClass(java.lang.Class);
  public void reapply(android.content.Context, android.view.View);
  public void removeAllViews(int);
  public void setAccessibilityTraversalAfter(int, int);
  public void setAccessibilityTraversalBefore(int, int);
  public void setBitmap(int, java.lang.String, android.graphics.Bitmap);
  public void setBlendMode(int, java.lang.String, android.graphics.BlendMode);
  public void setBoolean(int, java.lang.String, boolean);
  public void setBundle(int, java.lang.String, android.os.Bundle);
  public void setByte(int, java.lang.String, byte);
  public void setChar(int, java.lang.String, char);
  public void setCharSequence(int, java.lang.String, int);
  public void setCharSequence(int, java.lang.String, java.lang.CharSequence);
  public void setCharSequenceAttr(int, java.lang.String, int);
  public void setChronometer(int, long, java.lang.String, boolean);
  public void setChronometerCountDown(int, boolean);
  public void setColor(int, java.lang.String, int);
  public void setColorAttr(int, java.lang.String, int);
  public void setColorInt(int, java.lang.String, int, int);
  public void setColorStateList(int, java.lang.String, android.content.res.ColorStateList);
  public void setColorStateList(int, java.lang.String, android.content.res.ColorStateList, android.content.res.ColorStateList);
  public void setColorStateList(int, java.lang.String, int);
  public void setColorStateListAttr(int, java.lang.String, int);
  public void setCompoundButtonChecked(int, boolean);
  public void setContentDescription(int, java.lang.CharSequence);
  public void setDisplayedChild(int, int);
  public void setDouble(int, java.lang.String, double);
  public void setEmptyView(int, int);
  public void setFloat(int, java.lang.String, float);
  public void setFloatDimen(int, java.lang.String, float, int);
  public void setFloatDimen(int, java.lang.String, int);
  public void setFloatDimenAttr(int, java.lang.String, int);
  public void setIcon(int, java.lang.String, android.graphics.drawable.Icon);
  public void setIcon(int, java.lang.String, android.graphics.drawable.Icon, android.graphics.drawable.Icon);
  public void setImageViewBitmap(int, android.graphics.Bitmap);
  public void setImageViewIcon(int, android.graphics.drawable.Icon);
  public void setImageViewResource(int, int);
  public void setImageViewUri(int, android.net.Uri);
  public void setInt(int, java.lang.String, int);
  public void setIntDimen(int, java.lang.String, float, int);
  public void setIntDimen(int, java.lang.String, int);
  public void setIntDimenAttr(int, java.lang.String, int);
  public void setIntent(int, java.lang.String, android.content.Intent);
  public void setLabelFor(int, int);
  public void setLightBackgroundLayoutId(int);
  public void setLong(int, java.lang.String, long);
  public void setOnCheckedChangeResponse(int, android.widget.RemoteViews$RemoteResponse);
  public void setOnClickFillInIntent(int, android.content.Intent);
  public void setOnClickPendingIntent(int, android.app.PendingIntent);
  public void setOnClickResponse(int, android.widget.RemoteViews$RemoteResponse);
  public void setOnStylusHandwritingPendingIntent(int, android.app.PendingIntent);
  public void setPendingIntentTemplate(int, android.app.PendingIntent);
  public void setProgressBar(int, int, int, boolean);
  public void setRadioGroupChecked(int, int);
  public void setRelativeScrollPosition(int, int);
  public void setRemoteAdapter(int, android.content.Intent);
  public void setRemoteAdapter(int, android.widget.RemoteViews$RemoteCollectionItems);
  public void setRemoteAdapter(int, int, android.content.Intent);
  public void setScrollPosition(int, int);
  public void setShort(int, java.lang.String, short);
  public void setString(int, java.lang.String, java.lang.String);
  public void setTextColor(int, int);
  public void setTextViewCompoundDrawables(int, int, int, int, int);
  public void setTextViewCompoundDrawablesRelative(int, int, int, int, int);
  public void setTextViewText(int, java.lang.CharSequence);
  public void setTextViewTextSize(int, int, float);
  public void setUri(int, java.lang.String, android.net.Uri);
  public void setViewLayoutHeight(int, float, int);
  public void setViewLayoutHeightAttr(int, int);
  public void setViewLayoutHeightDimen(int, int);
  public void setViewLayoutMargin(int, int, float, int);
  public void setViewLayoutMarginAttr(int, int, int);
  public void setViewLayoutMarginDimen(int, int, int);
  public void setViewLayoutWidth(int, float, int);
  public void setViewLayoutWidthAttr(int, int);
  public void setViewLayoutWidthDimen(int, int);
  public void setViewOutlinePreferredRadius(int, float, int);
  public void setViewOutlinePreferredRadiusAttr(int, int);
  public void setViewOutlinePreferredRadiusDimen(int, int);
  public void setViewPadding(int, int, int, int, int);
  public void setViewVisibility(int, int);
  public void showNext(int);
  public void showPrevious(int);
  public void writeToParcel(android.os.Parcel, int);
  public java.lang.Object clone() throws java.lang.CloneNotSupportedException;
  static {};
}
### android.util.SizeF
Compiled from "SizeF.java"
public final class android.util.SizeF implements android.os.Parcelable {
  public static final android.os.Parcelable$Creator<android.util.SizeF> CREATOR;
  public android.util.SizeF(float, float);
  public int describeContents();
  public boolean equals(java.lang.Object);
  public float getHeight();
  public float getWidth();
  public int hashCode();
  public static android.util.SizeF parseSizeF(java.lang.String) throws java.lang.NumberFormatException;
  public java.lang.String toString();
  public void writeToParcel(android.os.Parcel, int);
  static {};
}
### android.app.AlarmManager
Compiled from "AlarmManager.java"
public class android.app.AlarmManager {
  public static final java.lang.String ACTION_NEXT_ALARM_CLOCK_CHANGED;
  public static final java.lang.String ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED;
  public static final int ELAPSED_REALTIME;
  public static final int ELAPSED_REALTIME_WAKEUP;
  public static final long INTERVAL_DAY;
  public static final long INTERVAL_FIFTEEN_MINUTES;
  public static final long INTERVAL_HALF_DAY;
  public static final long INTERVAL_HALF_HOUR;
  public static final long INTERVAL_HOUR;
  public static final int RTC;
  public static final int RTC_WAKEUP;
  android.app.AlarmManager();
  public boolean canScheduleExactAlarms();
  public void cancel(android.app.AlarmManager$OnAlarmListener);
  public void cancel(android.app.PendingIntent);
  public void cancelAll();
  public android.app.AlarmManager$AlarmClockInfo getNextAlarmClock();
  public void set(int, long, android.app.PendingIntent);
  public void set(int, long, java.lang.String, android.app.AlarmManager$OnAlarmListener, android.os.Handler);
  public void setAlarmClock(android.app.AlarmManager$AlarmClockInfo, android.app.PendingIntent);
  public void setAndAllowWhileIdle(int, long, android.app.PendingIntent);
  public void setExact(int, long, android.app.PendingIntent);
  public void setExact(int, long, java.lang.String, android.app.AlarmManager$OnAlarmListener, android.os.Handler);
  public void setExactAndAllowWhileIdle(int, long, android.app.PendingIntent);
  public void setInexactRepeating(int, long, long, android.app.PendingIntent);
  public void setRepeating(int, long, long, android.app.PendingIntent);
  public void setTime(long);
  public void setTimeZone(java.lang.String);
  public void setWindow(int, long, long, android.app.PendingIntent);
  public void setWindow(int, long, long, java.lang.String, android.app.AlarmManager$OnAlarmListener, android.os.Handler);
  public void setWindow(int, long, long, java.lang.String, java.util.concurrent.Executor, android.app.AlarmManager$OnAlarmListener);
}
### android.app.ActivityManager
Compiled from "ActivityManager.java"
public class android.app.ActivityManager {
  public static final java.lang.String ACTION_REPORT_HEAP_LIMIT;
  public static final int LOCK_TASK_MODE_LOCKED;
  public static final int LOCK_TASK_MODE_NONE;
  public static final int LOCK_TASK_MODE_PINNED;
  public static final java.lang.String META_HOME_ALTERNATE;
  public static final int MOVE_TASK_NO_USER_ACTION;
  public static final int MOVE_TASK_WITH_HOME;
  public static final int RECENT_IGNORE_UNAVAILABLE;
  public static final int RECENT_WITH_EXCLUDED;
  android.app.ActivityManager();
  public int addAppTask(android.app.Activity, android.content.Intent, android.app.ActivityManager$TaskDescription, android.graphics.Bitmap);
  public void addApplicationStartInfoCompletionListener(java.util.concurrent.Executor, java.util.function.Consumer<android.app.ApplicationStartInfo>);
  public void addStartInfoTimestamp(int, long);
  public void appNotResponding(java.lang.String);
  public boolean clearApplicationUserData();
  public void clearWatchHeapLimit();
  public void dumpPackageState(java.io.FileDescriptor, java.lang.String);
  public android.util.Size getAppTaskThumbnailSize();
  public java.util.List<android.app.ActivityManager$AppTask> getAppTasks();
  public android.content.pm.ConfigurationInfo getDeviceConfigurationInfo();
  public java.util.List<android.app.ApplicationExitInfo> getHistoricalProcessExitReasons(java.lang.String, int, int);
  public java.util.List<android.app.ApplicationStartInfo> getHistoricalProcessStartReasons(int);
  public int getLargeMemoryClass();
  public int getLauncherLargeIconDensity();
  public int getLauncherLargeIconSize();
  public int getLockTaskModeState();
  public int getMemoryClass();
  public void getMemoryInfo(android.app.ActivityManager$MemoryInfo);
  public static void getMyMemoryState(android.app.ActivityManager$RunningAppProcessInfo);
  public android.os.Debug$MemoryInfo[] getProcessMemoryInfo(int[]);
  public java.util.List<android.app.ActivityManager$ProcessErrorStateInfo> getProcessesInErrorState();
  public java.util.List<android.app.ActivityManager$RecentTaskInfo> getRecentTasks(int, int) throws java.lang.SecurityException;
  public java.util.List<android.app.ActivityManager$RunningAppProcessInfo> getRunningAppProcesses();
  public android.app.PendingIntent getRunningServiceControlPanel(android.content.ComponentName) throws java.lang.SecurityException;
  public java.util.List<android.app.ActivityManager$RunningServiceInfo> getRunningServices(int) throws java.lang.SecurityException;
  public java.util.List<android.app.ActivityManager$RunningTaskInfo> getRunningTasks(int) throws java.lang.SecurityException;
  public boolean isActivityStartAllowedOnDisplay(android.content.Context, int, android.content.Intent);
  public boolean isBackgroundRestricted();
  public boolean isInLockTaskMode();
  public static boolean isLowMemoryKillReportSupported();
  public boolean isLowRamDevice();
  public static boolean isRunningInTestHarness();
  public static boolean isRunningInUserTestHarness();
  public static boolean isUserAMonkey();
  public void killBackgroundProcesses(java.lang.String);
  public void moveTaskToFront(int, int);
  public void moveTaskToFront(int, int, android.os.Bundle);
  public void removeApplicationStartInfoCompletionListener(java.util.function.Consumer<android.app.ApplicationStartInfo>);
  public void restartPackage(java.lang.String);
  public void setProcessStateSummary(byte[]);
  public static void setVrThread(int);
  public void setWatchHeapLimit(long);
}
### android.provider.CalendarContract$Events
Compiled from "CalendarContract.java"
public final class android.provider.CalendarContract$Events implements android.provider.BaseColumns,android.provider.CalendarContract$CalendarColumns,android.provider.CalendarContract$EventsColumns,android.provider.CalendarContract$SyncColumns {
  public static final android.net.Uri CONTENT_EXCEPTION_URI;
  public static final android.net.Uri CONTENT_URI;
  public static final android.net.Uri ENTERPRISE_CONTENT_URI;
  android.provider.CalendarContract$Events();
  static {};
}
### android.provider.CalendarContract
Compiled from "CalendarContract.java"
public final class android.provider.CalendarContract {
  public static final java.lang.String ACCOUNT_TYPE_LOCAL;
  public static final java.lang.String ACTION_EVENT_REMINDER;
  public static final java.lang.String ACTION_HANDLE_CUSTOM_EVENT;
  public static final java.lang.String ACTION_VIEW_MANAGED_PROFILE_CALENDAR_EVENT;
  public static final java.lang.String AUTHORITY;
  public static final java.lang.String CALLER_IS_SYNCADAPTER;
  public static final android.net.Uri CONTENT_URI;
  public static final java.lang.String EXTRA_CUSTOM_APP_URI;
  public static final java.lang.String EXTRA_EVENT_ALL_DAY;
  public static final java.lang.String EXTRA_EVENT_BEGIN_TIME;
  public static final java.lang.String EXTRA_EVENT_END_TIME;
  public static final java.lang.String EXTRA_EVENT_ID;
  android.provider.CalendarContract();
  public static boolean startViewCalendarEventInManagedProfile(android.content.Context, long, long, long, boolean, int);
  static {};
}

## v2 Checked
1. OK (`WeightRecord.getWeight()` returns `Mass`; `Mass.getInGrams()`, `Mass.fromGrams(double)`)
2. OK (`BloodPressureRecord.getSystolic()` / `getDiastolic()` return `Pressure`; `Pressure.getInMillimetersOfMercury()`, `Pressure.fromMillimetersOfMercury(double)`)
3. OK (`BloodPressureRecord.Builder(Metadata, Instant, int, Pressure, Pressure, int)`; constants are `BloodPressureRecord.BloodPressureMeasurementLocation.BLOOD_PRESSURE_MEASUREMENT_LOCATION_LEFT_UPPER_ARM` and `BloodPressureRecord.BodyPosition.BODY_POSITION_SITTING_DOWN`)
4. OK (`ReadRecordsRequestUsingFilters.Builder.setAscending(boolean)`)
5. OK (`InstantRecord.getTime()`, `IntervalRecord.getEndTime()`)
6. OK (`isOnDeviceRecognitionAvailable(Context)`, `createOnDeviceSpeechRecognizer(Context)`, `checkRecognitionSupport(Intent, Executor, RecognitionSupportCallback)`, `triggerModelDownload(Intent)`; an overload with `ModelDownloadListener` also exists)
7. OK (`RecognitionSupport.getInstalledOnDeviceLanguages()`, `getSupportedOnDeviceLanguages()`)
8. OK (`TextToSpeech.getVoices()` returns `Set<Voice>`, `Voice.isNetworkConnectionRequired()`, `Voice.getLocale()`, `TextToSpeech.setVoice(Voice)`)
9. OK (`new RemoteViews(Map<SizeF, RemoteViews>)`)
10. OK (`AlarmManager.setWindow(int, long, long, PendingIntent)`)
11. OK (`ActivityManager.isBackgroundRestricted()`)
12. OK (`CalendarContract.EXTRA_EVENT_BEGIN_TIME`, `EXTRA_EVENT_END_TIME`, `Events.CONTENT_URI`; `TITLE`, `EVENT_LOCATION`, `DESCRIPTION` are inherited by `Events` from `CalendarContract.EventsColumns`)

## CareLoop checked
Platform APIs added for CareLoop, checked against the android-36 android.jar, and LiteRT 2.3.0 checked
against the litert-api classes.jar.
1. OK (`BloodGlucoseRecord.getLevel()` returns `BloodGlucose`; `getInMillimolesPerLiter()`, `fromMillimolesPerLiter(double)`; `getRelationToMeal()`; constants in `BloodGlucoseRecord.RelationToMealType`: UNKNOWN 0, GENERAL 1, FASTING 2, BEFORE_MEAL 3, AFTER_MEAL 4)
2. OK (`BloodGlucoseRecord.Builder(Metadata, Instant, int specimenSource, BloodGlucose, int relationToMeal, int mealType)`; `SpecimenSource.SPECIMEN_SOURCE_CAPILLARY_BLOOD` is 2; `MealType.MEAL_TYPE_UNKNOWN` is 0)
3. OK (`HealthConnectManager.aggregateGroupByDuration(AggregateRecordsRequest<T>, Duration, Executor, OutcomeReceiver<List<AggregateRecordsGroupedByDurationResponse<T>>, HealthConnectException>)`; each response has `get`, `getDataOrigins`, `getStartTime`, `getEndTime`)
4. OK (`SleepSessionRecord.StageType`: UNKNOWN 0, AWAKE 1, SLEEPING 2, AWAKE_OUT_OF_BED 3, SLEEPING_LIGHT 4, SLEEPING_DEEP 5, SLEEPING_REM 6, AWAKE_IN_BED 7)
5. OK (`RespiratoryRateRecord.getRate()` returns double; `RestingHeartRateRecord.getBeatsPerMinute()` returns long)
6. OK (LiteRT: `CompiledModel.create(String path, CompiledModel.Options)`, `new CompiledModel.Options(Accelerator...)`, `createInputBuffers()`, `createOutputBuffers()`, `run(List<TensorBuffer>, List<TensorBuffer>)`; `TensorBuffer.writeFloat(float[])`, `readFloat()`; `JniHandle` is `AutoCloseable`; failures throw `LiteRtException`)
7. NOTE: with `Accelerator.NONE` the model does not compile ("Failed to compile model"), so the CPU (XNNPACK) accelerator is required. On an Apple-silicon emulator that reports SME2, XNNPACK crashes with SIGILL while compiling a FULLY_CONNECTED model; the demo models use element-wise ops instead, and `model.LoadGuard` protects against a crash loop.
