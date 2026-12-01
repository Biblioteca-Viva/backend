package org.bibliotecaviva.backend.integration;

import com.fasterxml.jackson.databind.JsonNode;
import org.bibliotecaviva.backend.application.dtos.CloudinaryUploadResult;
import org.bibliotecaviva.backend.application.services.CloudinaryService;
import org.bibliotecaviva.backend.domain.entities.BookClub;
import org.bibliotecaviva.backend.domain.entities.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BookClubControllerIntegrationTest extends IntegrationTestSupport {

    @MockitoBean
    private CloudinaryService cloudinaryService;

    @BeforeEach
    void setupCloudinary() {
        when(cloudinaryService.uploadImage(any()))
                .thenReturn(new CloudinaryUploadResult("https://res.cloudinary.com/test/capa.jpg", "bookclub/capa"));
    }

    @Test
    void participantsShouldBePublicAndExposeOrganizerAndStudents() throws Exception {
        User organizer = createActiveCurator();
        User student = createActiveStudent();
        BookClub club = createBookClubInDatabase(organizer, futureDate(2));
        club.getParticipants().add(student);
        bookClubRepository.saveAndFlush(club);

        mockMvc.perform(get("/bookclub/{id}/participants", club.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.organizer").value(organizer.getName()))
                .andExpect(jsonPath("$.students[0]").value(student.getName()));
    }

    @Test
    void shouldCreateListGetNextUpdateSubscribeUnsubscribeAndDeleteBookClub() throws Exception {
        User curator = createActiveCurator();
        User student = createActiveStudent();
        LocalDateTime date = futureDate(2);
        Map<String, Object> payload = bookClubPayload("Dom Casmurro", date);

        JsonNode createResponse = jsonFrom(mockMvc.perform(multipart("/bookclub")
                        .file(dataPart(payload))
                        .file(imagePart())
                        .header("Authorization", bearer(curator)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bookName").value("Dom Casmurro"))
                .andExpect(jsonPath("$.organizerName").value(curator.getName()))
                .andExpect(jsonPath("$.location").value("Biblioteca Municipal"))
                .andExpect(jsonPath("$.participantsCount").value(0))
                .andExpect(jsonPath("$.bookCoverUrl").value("https://res.cloudinary.com/test/capa.jpg"))
                .andReturn());
        UUID id = UUID.fromString(createResponse.get("id").asText());

        mockMvc.perform(get("/bookclub/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.bookName").value("Dom Casmurro"))
                .andExpect(jsonPath("$.participantsCount").value(0));

        mockMvc.perform(get("/bookclub/next"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.bookName").value("Dom Casmurro"));

        mockMvc.perform(get("/bookclub"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id.toString()))
                .andExpect(jsonPath("$.content[0].bookName").value("Dom Casmurro"));

        Map<String, Object> updatePayload = bookClubPayload("A Hora da Estrela", futureDate(3));
        mockMvc.perform(multipart(HttpMethod.PUT, "/bookclub/{id}", id)
                        .file(dataPart(updatePayload))
                        .header("Authorization", bearer(curator)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.bookName").value("A Hora da Estrela"))
                .andExpect(jsonPath("$.bookCoverUrl").value("https://res.cloudinary.com/test/capa.jpg"));

        mockMvc.perform(post("/bookclub/{id}/subscribe", id)
                        .header("Authorization", bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Presen\u00e7a confirmada com sucesso"));

        mockMvc.perform(get("/bookclub/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.participantsCount").value(1));

        mockMvc.perform(post("/bookclub/{id}/subscribe", id)
                        .header("Authorization", bearer(student)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        mockMvc.perform(post("/bookclub/{id}/unsubscribe", id)
                        .header("Authorization", bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Presen\u00e7a cancelada com sucesso"));

        mockMvc.perform(get("/bookclub/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.participantsCount").value(0));

        mockMvc.perform(delete("/bookclub/{id}", id)
                        .header("Authorization", bearer(curator)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/bookclub/{id}", id))
                .andExpect(status().isNotFound());
    }

    @Test
    void createShouldReturnConflictWhenMonthAlreadyHasBookClub() throws Exception {
        User curator = createActiveCurator();
        LocalDateTime date = futureDate(4);
        createBookClubInDatabase(curator, date.withDayOfMonth(5));

        mockMvc.perform(multipart("/bookclub")
                        .file(dataPart(bookClubPayload("Outro livro", date.withDayOfMonth(20))))
                        .file(imagePart())
                        .header("Authorization", bearer(curator)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void createShouldReturnBadRequestForInvalidPayload() throws Exception {
        User curator = createActiveCurator();
        Map<String, Object> payload = bookClubPayload("Do", futureDate(5));

        mockMvc.perform(multipart("/bookclub")
                        .file(dataPart(payload))
                        .file(imagePart())
                        .header("Authorization", bearer(curator)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.invalidFields").isArray());
    }

    @Test
    void subscribeShouldReturnConflictWhenParticipantLimitIsReached() throws Exception {
        User curator = createActiveCurator();
        BookClub bookClub = createBookClubInDatabase(curator, futureDate(6));
        for (int i = 0; i < 25; i++) {
            bookClub.getParticipants().add(createActiveStudent());
        }
        bookClubRepository.saveAndFlush(bookClub);
        User extraStudent = createActiveStudent();

        mockMvc.perform(post("/bookclub/{id}/subscribe", bookClub.getId())
                        .header("Authorization", bearer(extraStudent)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void studentShouldNotBeAbleToCreateBookClub() throws Exception {
        User student = createActiveStudent();
        Map<String, Object> payload = bookClubPayload("Capitães da Areia", futureDate(8));

        mockMvc.perform(multipart("/bookclub")
                        .file(dataPart(payload))
                        .file(imagePart())
                        .header("Authorization", bearer(student)))
                .andExpect(status().isForbidden());
    }

    @Test
    void curatorShouldBeAbleToCreateBookClub() throws Exception {
        User curator = createActiveCurator();
        Map<String, Object> payload = bookClubPayload("Vidas Secas", futureDate(9));

        mockMvc.perform(multipart("/bookclub")
                        .file(dataPart(payload))
                        .file(imagePart())
                        .header("Authorization", bearer(curator)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bookName").value("Vidas Secas"))
                .andExpect(jsonPath("$.organizerName").value(curator.getName()));
    }

    @Test
    void adminShouldBeAbleToCreateBookClub() throws Exception {
        User admin = createActiveAdmin();
        Map<String, Object> payload = bookClubPayload("Grande Sertão: Veredas", futureDate(10));

        mockMvc.perform(multipart("/bookclub")
                        .file(dataPart(payload))
                        .file(imagePart())
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bookName").value("Grande Sertão: Veredas"))
                .andExpect(jsonPath("$.organizerName").value(admin.getName()));
    }

    @Test
    void anonymousUserShouldNotCreateBookClub() throws Exception {
        mockMvc.perform(multipart("/bookclub")
                        .file(dataPart(bookClubPayload("Dom Casmurro", futureDate(7))))
                        .file(imagePart()))
                .andExpect(status().isForbidden());
    }

    private Map<String, Object> bookClubPayload(String bookName, LocalDateTime date) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("bookName", bookName);
        payload.put("bookSynopses", "Sinopse valida para o clube do livro de teste");
        payload.put("bookAuthor", "Machado de Assis");
        payload.put("date", date.toString());
        payload.put("location", "Biblioteca Municipal");
        return payload;
    }

    private MockMultipartFile dataPart(Map<String, Object> payload) throws Exception {
        return new MockMultipartFile("data", "", MediaType.APPLICATION_JSON_VALUE, json(payload).getBytes());
    }

    private MockMultipartFile imagePart() {
        return new MockMultipartFile("image", "capa.jpg", "image/jpeg", "capa".getBytes());
    }

    private LocalDateTime futureDate(int monthsFromNow) {
        return LocalDateTime.now()
                .plusMonths(monthsFromNow)
                .withDayOfMonth(10)
                .withHour(19)
                .withMinute(30)
                .withSecond(0)
                .withNano(0);
    }
}
