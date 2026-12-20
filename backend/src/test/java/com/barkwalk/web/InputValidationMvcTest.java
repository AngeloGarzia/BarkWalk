package com.barkwalk.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.barkwalk.attendance.service.AttendanceService;
import com.barkwalk.attendance.web.AttendanceController;
import com.barkwalk.booking.service.BookingService;
import com.barkwalk.booking.web.BookingController;
import com.barkwalk.payment.service.CheckoutService;
import com.barkwalk.dog.service.DogService;
import com.barkwalk.dog.web.DogController;
import com.barkwalk.moderation.service.ModerationService;
import com.barkwalk.moderation.web.ReportController;
import com.barkwalk.review.service.ReviewService;
import com.barkwalk.review.service.WalkRatingService;
import com.barkwalk.review.web.ReviewController;
import com.barkwalk.review.web.WalkRatingController;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

@ExtendWith(MockitoExtension.class)
class InputValidationMvcTest {

    @Mock private DogService dogService;
    @Mock private BookingService bookingService;
    @Mock private CheckoutService checkoutService;
    @Mock private ModerationService moderationService;
    @Mock private ReviewService reviewService;
    @Mock private WalkRatingService walkRatingService;
    @Mock private AttendanceService attendanceService;

    private MockMvc dogs;
    private MockMvc bookings;
    private MockMvc reports;
    private MockMvc reviews;
    private MockMvc ratings;
    private MockMvc attendance;

    @BeforeEach
    void setUp() {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        ApiExceptionHandler advice = new ApiExceptionHandler();
        dogs = mvc(new DogController(dogService), validator, advice);
        bookings = mvc(new BookingController(bookingService, checkoutService), validator, advice);
        reports = mvc(new ReportController(moderationService), validator, advice);
        reviews = mvc(new ReviewController(reviewService), validator, advice);
        ratings = mvc(new WalkRatingController(walkRatingService), validator, advice);
        attendance = mvc(new AttendanceController(attendanceService), validator, advice);
    }

    @Test
    void dogInvalidSexIsBadRequest() throws Exception {
        dogs.perform(post("/api/dogs").contentType(MediaType.APPLICATION_JSON).content(dogJson("OTHER", "MEDIUM", "12.5", "2020-01-01", "123", "ok")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void dogInvalidTraitEnumsAreBadRequest() throws Exception {
        dogs.perform(post("/api/dogs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dogJson("MALE", "HUGE", "12.5", "2020-01-01", "123", "ok")))
                .andExpect(status().isBadRequest());
        dogs.perform(post("/api/dogs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"name":"Rex","breed":"Berger","birthDate":"2020-01-01","sex":"MALE","sterilized":true,\
                                "weightKg":12.5,"sizeCategory":"MEDIUM","energyLevel":"WILD","sociabilityDogs":"GOOD",\
                                "sociabilityHumans":"GOOD"}
                                """))
                .andExpect(status().isBadRequest());
        dogs.perform(post("/api/dogs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"name":"Rex","breed":"Berger","birthDate":"2020-01-01","sex":"MALE","sterilized":true,\
                                "weightKg":12.5,"sizeCategory":"MEDIUM","energyLevel":"MEDIUM","sociabilityDogs":"ANGRY",\
                                "sociabilityHumans":"GOOD"}
                                """))
                .andExpect(status().isBadRequest());
        dogs.perform(post("/api/dogs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"name":"Rex","breed":"Berger","birthDate":"2020-01-01","sex":"MALE","sterilized":true,\
                                "weightKg":12.5,"sizeCategory":"MEDIUM","energyLevel":"MEDIUM","sociabilityDogs":"GOOD",\
                                "sociabilityHumans":"ANGRY"}
                                """))
                .andExpect(status().isBadRequest());
        dogs.perform(post("/api/dogs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"name":"Rex","breed":"Berger","birthDate":"2020-01-01","sex":"MALE","sterilized":true,\
                                "weightKg":12.5,"sizeCategory":"MEDIUM","energyLevel":"MEDIUM","sociabilityDogs":"GOOD",\
                                "sociabilityHumans":"GOOD","recallLevel":"MAYBE","leashPulling":"MAYBE","dangerCategory":"9"}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void dogWeightOutOfRangeIsBadRequest() throws Exception {
        dogs.perform(post("/api/dogs").contentType(MediaType.APPLICATION_JSON).content(dogJson("MALE", "MEDIUM", "0.4", "2020-01-01", "123", "ok")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void dogBirthDateInFutureIsBadRequest() throws Exception {
        dogs.perform(post("/api/dogs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dogJson("MALE", "MEDIUM", "12.5", LocalDate.now().plusDays(1).toString(), "123", "ok")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void dogBirthDateOlderThanThirtyYearsIsBadRequest() throws Exception {
        dogs.perform(post("/api/dogs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dogJson(
                                "MALE",
                                "MEDIUM",
                                "12.5",
                                LocalDate.now().minusYears(30).minusDays(1).toString(),
                                "123",
                                "ok")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void dogIdentificationTooLongIsBadRequest() throws Exception {
        dogs.perform(post("/api/dogs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dogJson("MALE", "MEDIUM", "12.5", "2020-01-01", "x".repeat(51), "ok")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void dogAttentionNotesTooLongIsBadRequest() throws Exception {
        dogs.perform(post("/api/dogs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dogJson("MALE", "MEDIUM", "12.5", "2020-01-01", "123", "n".repeat(1001))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void documentUnknownTypeIsBadRequest() throws Exception {
        dogs.perform(post("/api/dogs/1/documents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"docType\":\"VACCINE\",\"filename\":\"a.pdf\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void documentFilenameTooLongIsBadRequest() throws Exception {
        dogs.perform(post("/api/dogs/1/documents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"docType\":\"VACCINATION\",\"filename\":\"" + "f".repeat(121) + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void bookingMissingIdsIsBadRequest() throws Exception {
        bookings.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"communityAck\":false,\"trial\":false}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void reportReasonTooLongIsBadRequest() throws Exception {
        reports.perform(post("/api/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"USER\",\"targetId\":1,\"reason\":\"" + "r".repeat(1001) + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void reviewCommentTooLongIsBadRequest() throws Exception {
        reviews.perform(post("/api/reviews")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"walkId\":1,\"targetUserId\":2,\"rating\":5,\"comment\":\"" + "c".repeat(1001) + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void reviewReplyTooLongIsBadRequest() throws Exception {
        reviews.perform(post("/api/reviews/1/reply")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reply\":\"" + "c".repeat(1001) + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void walkRatingCommentTooLongIsBadRequest() throws Exception {
        ratings.perform(post("/api/walk-ratings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"walkId\":1,\"rating\":4,\"comment\":\"" + "c".repeat(1001) + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void walkReportDurationOutOfRangeIsBadRequest() throws Exception {
        attendance.perform(post("/api/attendance/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"walkId\":1,\"actualDurationMinutes\":0}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void walkReportRouteTooLongIsBadRequest() throws Exception {
        attendance.perform(post("/api/attendance/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"walkId\":1,\"routeDone\":\"" + "p".repeat(2001) + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void walkReportDogNoteTooLongIsBadRequest() throws Exception {
        attendance.perform(post("/api/attendance/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"walkId\":1,\"dogNotes\":[{\"dogId\":1,\"comment\":\"" + "c".repeat(1001) + "\"}]}"))
                .andExpect(status().isBadRequest());
    }

    private static MockMvc mvc(Object controller, LocalValidatorFactoryBean validator, ApiExceptionHandler advice) {
        return MockMvcBuilders.standaloneSetup(controller)
                .setValidator(validator)
                .setControllerAdvice(advice)
                .build();
    }

    private static String dogJson(
            String sex, String size, String weight, String birthDate, String identification, String notes) {
        return """
                {"name":"Rex","breed":"Berger","birthDate":"%s","sex":"%s","sterilized":true,"weightKg":%s,\
                "sizeCategory":"%s","identificationNumber":"%s","energyLevel":"MEDIUM",\
                "sociabilityDogs":"GOOD","sociabilityHumans":"GOOD","attentionNotes":"%s"}
                """
                .formatted(birthDate, sex, weight, size, identification, notes);
    }
}
