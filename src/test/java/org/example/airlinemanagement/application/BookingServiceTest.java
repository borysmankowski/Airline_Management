package org.example.airlinemanagement.application;

import org.example.airlinemanagement.application.commands.create.CreateBookingCommand;
import org.example.airlinemanagement.application.commands.create.CreatePassengerCommand;
import org.example.airlinemanagement.domain.*;
import org.example.airlinemanagement.infrastructure.mapper.BookingDto;
import org.example.airlinemanagement.infrastructure.mapper.BookingMapper;
import org.example.airlinemanagement.infrastructure.repository.BookingRepository;
import org.example.airlinemanagement.infrastructure.repository.FlightRepository;
import org.example.airlinemanagement.infrastructure.repository.PassengerRepository;
import org.example.airlinemanagement.infrastructure.repository.UserRepository;
import org.example.airlinemanagement.shared.IcaoCode;
import org.example.airlinemanagement.shared.Money;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Warsaw");
    private static final Instant NOW = Instant.parse("2026-11-24T10:00:00Z");

    @Spy
    private final Clock clock = Clock.fixed(NOW, ZONE);

    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private FlightRepository flightRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private BookingMapper bookingMapper;
    @Mock
    private BookingProperties bookingProperties;
    @Mock
    private PassengerRepository passengerRepository;

    @InjectMocks
    private BookingService bookingService;

    @Test
    void shouldCreateBooking() {

        User user = createTestUser();
        Flight flight = createTestFlight();
        BookingDto expectedDto = mock(BookingDto.class);

        given(userRepository.findByEmail(any()))
                .willReturn(Optional.of(user));

        given(flightRepository.findById(any()))
                .willReturn(Optional.of(flight));

        given(passengerRepository.findByEmail(any()))
                .willReturn(Optional.empty());

        given(passengerRepository.save(any(Passenger.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        given(bookingProperties.timeout())
                .willReturn(Duration.ofMinutes(3));

        given(bookingRepository.save(any(Booking.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        given(bookingMapper.toDto(any(Booking.class)))
                .willReturn(expectedDto);

        BookingDto result = bookingService.createBooking(createBookingCommand());

        ArgumentCaptor<Booking> captor = ArgumentCaptor.forClass(Booking.class);
        then(bookingRepository).should().save(captor.capture());
        then(passengerRepository).should().save(any(Passenger.class));

        Booking saved = captor.getValue();

        assertThat(result).isSameAs(expectedDto);
        assertThat(saved.getUser().getId()).isSameAs(createTestUser().getId());
        assertThat(saved.getUser().getEmail()).isSameAs(createTestUser().getEmail());
        assertThat(saved.getUser().getName()).isSameAs(createTestUser().getName());
        assertThat(saved.getUser().getSurname()).isSameAs(createTestUser().getSurname());
        assertThat(saved.getFlight().getFlightNo()).isSameAs(createTestFlight().getFlightNo());
        assertThat(saved.getFlight().getAirportFrom().getId()).isSameAs(createTestFlight().getAirportFrom().getId());
        assertThat(saved.getFlight().getAirportTo().getId()).isSameAs(createTestFlight().getAirportTo().getId());
        assertThat(saved.getFlight().getFlightNo()).isSameAs(createTestFlight().getFlightNo());
        assertThat(saved.getStatus()).isEqualTo(BookingStatus.IN_PROGRESS);
    }

    @Test
    void create_EmailNotFound_ThrowsException(){

        String email = "google@google.com";

        CreateBookingCommand command = new CreateBookingCommand(1, List.of(createPassengerCommand()), email);

        given(userRepository.findByEmail(email)).willReturn(Optional.empty());

        assertThatThrownBy(() -> bookingService.createBooking(command))
                .isInstanceOf(NotFoundException.class)
                .hasMessageContaining(email);

        ArgumentCaptor<String> emailCaptor = ArgumentCaptor.forClass(String.class);
        then(userRepository).should().findByEmail(emailCaptor.capture());
        assertThat(emailCaptor.getValue()).isEqualTo(email);

        then(flightRepository).shouldHaveNoInteractions();
        then(passengerRepository).shouldHaveNoInteractions();
        then(bookingRepository).shouldHaveNoInteractions();
    }

    @Test
    void create_FlightNotFoundById_ThrowsException(){

        User user = createTestUser();

        CreateBookingCommand command = new CreateBookingCommand(1, List.of(createPassengerCommand()), user.getEmail());

        given(userRepository.findByEmail(createTestUser().getEmail())).willReturn(Optional.of(user));
        given(flightRepository.findById(1)).willReturn(Optional.empty());

        assertThatThrownBy(() -> bookingService.createBooking(command))
                .isInstanceOf(NotFoundException.class)
                .hasMessageContaining("Flight id: 1 was not found!");

        ArgumentCaptor<Integer> integerArgumentCaptor = ArgumentCaptor.forClass(Integer.class);
        then(flightRepository).should().findById(integerArgumentCaptor.capture());
        assertThat(integerArgumentCaptor.getValue()).isEqualTo(1);

        then(passengerRepository).shouldHaveNoInteractions();
        then(bookingRepository).shouldHaveNoInteractions();
    }

    @Test
    void create_FlightHasAlreadyDeparted_ThrowsException() {

        User user = createTestUser();
        Flight departedFlight = createTestFlight(ZonedDateTime.now(clock).minusHours(1));

        CreateBookingCommand command = new CreateBookingCommand(
                1, List.of(createPassengerCommand()), user.getEmail());

        given(userRepository.findByEmail(user.getEmail())).willReturn(Optional.of(user));
        given(flightRepository.findById(1)).willReturn(Optional.of(departedFlight));

        assertThatThrownBy(() -> bookingService.createBooking(command))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Flight has already departed");

        then(passengerRepository).shouldHaveNoInteractions();
        then(bookingRepository).shouldHaveNoInteractions();
    }

    @Test
    void getAllBookings() {
    }

    @Test
    void confirmBooking() {
    }

    @Test
    void cancelBooking() {
    }

    private Flight createTestFlight() {
        return createTestFlight(ZonedDateTime.now(clock).plusMinutes(5));
    }

    private Flight createTestFlight(ZonedDateTime departure) {
        Airport from = Airport.register(new IcaoCode("EPPO"), "Poland", "Poznan");
        Airport to = Airport.register(new IcaoCode("EPWA"), "Poland", "Warsaw");

        return Flight.create("LO12", from, to,
                departure, departure.plusDays(1),
                12, new Money(BigDecimal.valueOf(123)));
    }

    private User createTestUser(){
        return User.create("email@gmail.com", "asd", "Jarek", "Tusk", Role.ADMIN, ZonedDateTime.now());
    }

    private CreatePassengerCommand createPassengerCommand(){
        return new CreatePassengerCommand("Jan", "Kowalski", "jan.kowalski@gmail.com", LocalDate.of(1990, 5, 20));
    }

    private CreateBookingCommand createBookingCommand(){
        return new CreateBookingCommand(1, List.of(createPassengerCommand()), "email@gmail.com");
    }

}