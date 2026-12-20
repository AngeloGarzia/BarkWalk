package com.barkwalk.config;

import com.barkwalk.booking.domain.Booking;
import com.barkwalk.booking.repository.BookingRepository;
import com.barkwalk.city.domain.City;
import com.barkwalk.city.repository.CityRepository;
import com.barkwalk.common.Role;
import com.barkwalk.dog.domain.Dog;
import com.barkwalk.dog.domain.DogDocument;
import com.barkwalk.dog.repository.DogDocumentRepository;
import com.barkwalk.dog.repository.DogRepository;
import com.barkwalk.dog.service.DogDossierService;
import com.barkwalk.membership.domain.Membership;
import com.barkwalk.membership.domain.MembershipPlan;
import com.barkwalk.membership.repository.MembershipPlanRepository;
import com.barkwalk.membership.repository.MembershipRepository;
import com.barkwalk.messaging.domain.Conversation;
import com.barkwalk.messaging.domain.ConversationMember;
import com.barkwalk.messaging.domain.Message;
import com.barkwalk.messaging.repository.ConversationMemberRepository;
import com.barkwalk.messaging.repository.ConversationRepository;
import com.barkwalk.messaging.repository.MessageRepository;
import com.barkwalk.messaging.service.MessagingService;
import com.barkwalk.review.domain.WalkRating;
import com.barkwalk.review.repository.WalkRatingRepository;
import com.barkwalk.user.domain.Profile;
import com.barkwalk.user.domain.User;
import com.barkwalk.user.repository.ProfileRepository;
import com.barkwalk.user.repository.UserRepository;
import com.barkwalk.walk.domain.MeetingPoint;
import com.barkwalk.walk.domain.Walk;
import com.barkwalk.walk.repository.MeetingPointRepository;
import com.barkwalk.walk.repository.WalkRepository;
import com.barkwalk.walk.service.WalkDifficultyCalculator;
import com.barkwalk.walker.domain.WalkerProfile;
import com.barkwalk.walker.repository.WalkerProfileRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Complète le jeu démo (sans écraser l'existant) : cohortes réalistes + historique ~6 mois
 * (chiens, balades, réservations, messages, notes).
 */
@Component
@Order(200)
@ConditionalOnProperty(name = "barkwalk.demo.seed-users", havingValue = "true", matchIfMissing = false)
public class DemoDenseHistorySeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDenseHistorySeeder.class);
    private static final String MARKER_EMAIL = "dense-history@barkwalk.fr";
    private static final String PASSWORD = "Admin123!";
    private static final String TITLE_PREFIX = "Histo · ";

    private static final String[] FIRST_NAMES = {
        "Emma", "Lucas", "Chloé", "Noah", "Léa", "Hugo", "Manon", "Louis", "Inès", "Gabriel",
        "Jade", "Arthur", "Louise", "Raphaël", "Alice", "Adam", "Lina", "Paul", "Mila", "Nathan",
        "Zoé", "Tom", "Sarah", "Ethan", "Clara", "Maxime", "Anaïs", "Julien", "Nina", "Théo"
    };
    private static final String[] LAST_NAMES = {
        "Martin", "Bernard", "Dubois", "Thomas", "Robert", "Richard", "Petit", "Durand", "Leroy", "Moreau",
        "Simon", "Laurent", "Lefebvre", "Michel", "Garcia", "David", "Bertrand", "Roux", "Vincent", "Fournier",
        "Morel", "Girard", "André", "Mercier", "Dupont", "Lambert", "Bonnet", "François", "Martinez", "Legrand"
    };
    private static final String[] DOG_NAMES = {
        "Rex", "Nala", "Milo", "Luna", "Kiwi", "Oscar", "Bella", "Max", "Coco", "Rocky",
        "Maya", "Buddy", "Loki", "Daisy", "Simba", "Chloe", "Apollo", "Ruby", "Thor", "Molly",
        "Ace", "Iris", "Ziggy", "Nessie", "Bandit", "Pepper", "Shadow", "Olive", "Finn", "Hazel",
        "Jazz", "Maple", "Oreo", "Pasha", "Quinn", "Sky", "Tango", "Uma", "Volt", "Willow"
    };
    private static final String[] BREEDS = {
        "Labrador", "Berger allemand", "Golden Retriever", "Border Collie", "Beagle",
        "Caniche", "Jack Russell", "Bouvier bernois", "Husky", "Bulldog français",
        "Cocker", "Yorkshire", "Boxer", "Shiba", "Croisé / Mixte"
    };
    private static final String[] SIZES = {"TINY", "SMALL", "MEDIUM", "LARGE", "GIANT"};
    private static final String[] ENERGIES = {"VERY_LOW", "LOW", "MEDIUM", "HIGH", "VERY_HIGH"};
    private static final String[] SOCIABILITIES = {"EXCELLENT", "GOOD", "AVERAGE", "FRAGILE", "UNKNOWN"};
    private static final String[] TERRAINS = {"FLAT", "PARK", "FOREST", "TRAIL", "MOUNTAIN"};
    private static final String[] WALK_TYPES = {"STAFF_GUIDED", "INDEP_GUIDED", "COMMUNITY"};
    private static final String[] CHAT_SNIPPETS = {
        "On se retrouve au point de rendez-vous 10 min avant ?",
        "Mon chien est un peu excité le matin, je le tiens en laisse.",
        "Super balade, merci !",
        "Il y a de l'ombre sur le parcours ?",
        "J'arrive avec 5 minutes de retard.",
        "Eau dispo sur place ?",
        "On a adoré le parcours d'hier.",
        "Attention aux cyclistes près des berges.",
        "Je confirme la présence de Nala.",
        "Beau temps prévu, parfait pour les chiens."
    };
    private static final String[] MEMBER_DM_OPENERS = {
        "Salut ! Tu viens à la balade de ce week-end ?",
        "Coucou, ton chien s'entend bien avec les petits gabarits ?",
        "Hey, tu connais un bon coin ombragé vers Tête d'Or ?",
        "On s'était croisés à Bellecour — content de te retrouver ici !",
        "Tu as testé la balade communautaire récemment ?",
        "Besoin d'un conseil laisse / harnais pour un border ?",
        "Salut, tu serais partant pour une balade matinale ?",
        "Hello ! Tu as une adresse véto de confiance à Lyon ?"
    };
    private static final String[] MEMBER_DM_REPLIES = {
        "Oui avec plaisir, je regarde mon agenda.",
        "Carrément — mon chien est super sociable.",
        "Oui, je te partage le créneau dès que c'est publié.",
        "Top idée, on se calerait vers 9h ?",
        "Oui j'y étais samedi, super ambiance.",
        "Je te conseille un harnais Y, ça change tout.",
        "OK pour moi, on se dit ça en message la veille.",
        "Oui, clinique près de Gerland, très bien."
    };
    private static final String[] MEMBER_DM_CLOSERS = {
        "Parfait, à très vite 🐾",
        "Merci beaucoup !",
        "Super, on reste en contact.",
        "Nickel, bon week-end !",
        "Hâte d'y être.",
        "Cool, merci pour l'info."
    };
    private static final String[] RATING_COMMENTS = {
        "Très bonne ambiance, chiens bien gérés.",
        "Parcours agréable, un peu court.",
        "Encadrement top, on revient.",
        "Groupe sympa, rythme adapté.",
        "Point de RDV facile à trouver."
    };

    private record Spot(String name, String address, double lat, double lng) {}

    private static final List<Spot> LYON_SPOTS = List.of(
            new Spot("Parc de la Tête d'Or", "Boulevard des Belges, 69006 Lyon", 45.781, 4.853),
            new Spot("Place Bellecour", "Place Bellecour, 69002 Lyon", 45.7578, 4.8320),
            new Spot("Place de la Croix-Rousse", "Place de la Croix-Rousse, 69004 Lyon", 45.7797, 4.8318),
            new Spot("Parc de Gerland", "Avenue Tony Garnier, 69007 Lyon", 45.7265, 4.8255),
            new Spot("Quai Saint-Vincent", "Quai Saint-Vincent, 69001 Lyon", 45.7688, 4.8195));

    private record Booker(User user, Dog dog) {}

    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final PasswordEncoder passwordEncoder;
    private final CityRepository cityRepository;
    private final MembershipPlanRepository planRepository;
    private final MembershipRepository membershipRepository;
    private final DogRepository dogRepository;
    private final DogDocumentRepository dogDocumentRepository;
    private final WalkerProfileRepository walkerProfileRepository;
    private final MeetingPointRepository meetingPointRepository;
    private final WalkRepository walkRepository;
    private final BookingRepository bookingRepository;
    private final WalkDifficultyCalculator difficultyCalculator;
    private final MessagingService messagingService;
    private final ConversationRepository conversationRepository;
    private final ConversationMemberRepository memberRepository;
    private final MessageRepository messageRepository;
    private final WalkRatingRepository walkRatingRepository;

    public DemoDenseHistorySeeder(
            UserRepository userRepository,
            ProfileRepository profileRepository,
            PasswordEncoder passwordEncoder,
            CityRepository cityRepository,
            MembershipPlanRepository planRepository,
            MembershipRepository membershipRepository,
            DogRepository dogRepository,
            DogDocumentRepository dogDocumentRepository,
            WalkerProfileRepository walkerProfileRepository,
            MeetingPointRepository meetingPointRepository,
            WalkRepository walkRepository,
            BookingRepository bookingRepository,
            WalkDifficultyCalculator difficultyCalculator,
            MessagingService messagingService,
            ConversationRepository conversationRepository,
            ConversationMemberRepository memberRepository,
            MessageRepository messageRepository,
            WalkRatingRepository walkRatingRepository) {
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.passwordEncoder = passwordEncoder;
        this.cityRepository = cityRepository;
        this.planRepository = planRepository;
        this.membershipRepository = membershipRepository;
        this.dogRepository = dogRepository;
        this.dogDocumentRepository = dogDocumentRepository;
        this.walkerProfileRepository = walkerProfileRepository;
        this.meetingPointRepository = meetingPointRepository;
        this.walkRepository = walkRepository;
        this.bookingRepository = bookingRepository;
        this.difficultyCalculator = difficultyCalculator;
        this.messagingService = messagingService;
        this.conversationRepository = conversationRepository;
        this.memberRepository = memberRepository;
        this.messageRepository = messageRepository;
        this.walkRatingRepository = walkRatingRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Instant epoch = Instant.now().minus(180, ChronoUnit.DAYS);
        long histoWalks = walkRepository.findAll().stream()
                .filter(w -> w.getTitle() != null && w.getTitle().startsWith(TITLE_PREFIX))
                .count();
        if (userRepository.findByEmailIgnoreCase(MARKER_EMAIL).isPresent() && histoWalks >= 80) {
            log.info("Dense history demo already present ({} histo walks) — topping up member DMs.", histoWalks);
            seedMemberToMemberMessages(epoch);
            return;
        }

        Long lyonId = cityRepository.search("69001", PageRequest.of(0, 1)).stream()
                .findFirst()
                .map(City::getId)
                .orElseGet(() -> cityRepository.findAll().stream().findFirst().map(City::getId).orElse(null));
        if (lyonId == null) {
            log.warn("Dense history seed skipped: no city available.");
            return;
        }

        List<User> encadrants = seedCohort(
                "encadrant", 10, Set.of(Role.USER, Role.MEMBER, Role.COMMUNITY_ORG), lyonId, epoch, true);
        List<User> salaries = seedCohort("salarie", 3, Set.of(Role.USER, Role.WALKER_STAFF), lyonId, epoch, false);
        List<User> indeps = seedCohort("indep", 15, Set.of(Role.USER, Role.WALKER_INDEP), lyonId, epoch, false);
        List<User> owners = seedCohort("user", 30, Set.of(Role.USER), lyonId, epoch, false);

        List<WalkerProfile> staffProfiles = new ArrayList<>();
        for (int i = 0; i < salaries.size(); i++) {
            User u = salaries.get(i);
            staffProfiles.add(ensureWalkerProfile(
                    u.getId(),
                    "STAFF",
                    "Encadrant salarié Bark & Walk #" + (i + 1),
                    new BigDecimal("4." + (5 + (i % 4))),
                    20 + i * 3,
                    epoch.plus(i * 3L, ChronoUnit.DAYS)));
        }

        List<WalkerProfile> indepProfiles = new ArrayList<>();
        for (int i = 0; i < indeps.size(); i++) {
            User u = indeps.get(i);
            WalkerProfile wp = ensureWalkerProfile(
                    u.getId(),
                    "INDEP",
                    "Promeneur indépendant #" + (i + 1),
                    new BigDecimal("4." + (3 + (i % 6))),
                    8 + i * 2,
                    epoch.plus(i * 2L, ChronoUnit.DAYS));
            ensureIndepDocs(wp, i);
            indepProfiles.add(wp);
        }

        for (User org : encadrants) {
            ensureActiveMembership(org.getId(), epoch.plus(10, ChronoUnit.DAYS));
            enrichOrgStatus(org.getId(), "ACTIVE", 12 + (int) (org.getId() % 20));
        }

        List<Booker> bookers = new ArrayList<>();
        for (int i = 0; i < owners.size(); i++) {
            User owner = owners.get(i);
            boolean member = i % 3 != 2; // ~2/3 adhérents
            if (member) {
                Set<Role> roles = new HashSet<>(owner.getRoles());
                roles.add(Role.MEMBER);
                owner.setRoles(roles);
                userRepository.save(owner);
                ensureActiveMembership(owner.getId(), epoch.plus(7 + i, ChronoUnit.DAYS));
            }
            enrichCompletedWalks(owner.getId(), 4 + (i % 18));

            Dog primary = ensureDog(
                    owner.getId(),
                    DOG_NAMES[i % DOG_NAMES.length],
                    BREEDS[i % BREEDS.length],
                    SIZES[i % SIZES.length],
                    ENERGIES[(i * 2) % ENERGIES.length],
                    SOCIABILITIES[i % SOCIABILITIES.length],
                    String.format(Locale.ROOT, "%02d", (i % 20) + 1),
                    epoch.plus(i, ChronoUnit.DAYS));
            bookers.add(new Booker(owner, primary));

            if (i % 4 == 0) {
                Dog second = ensureDog(
                        owner.getId(),
                        DOG_NAMES[(i + 17) % DOG_NAMES.length],
                        BREEDS[(i + 5) % BREEDS.length],
                        SIZES[(i + 2) % SIZES.length],
                        ENERGIES[(i + 1) % ENERGIES.length],
                        SOCIABILITIES[(i + 2) % SOCIABILITIES.length],
                        String.format(Locale.ROOT, "%02d", ((i + 7) % 20) + 1),
                        epoch.plus(i + 2L, ChronoUnit.DAYS));
                bookers.add(new Booker(owner, second));
            }
        }

        // Chiens aussi pour quelques encadrants (organisent + participent parfois).
        for (int i = 0; i < Math.min(6, encadrants.size()); i++) {
            User org = encadrants.get(i);
            Dog dog = ensureDog(
                    org.getId(),
                    DOG_NAMES[(i + 11) % DOG_NAMES.length],
                    BREEDS[(i + 3) % BREEDS.length],
                    SIZES[(i + 1) % SIZES.length],
                    ENERGIES[i % ENERGIES.length],
                    "GOOD",
                    String.format(Locale.ROOT, "%02d", ((i + 3) % 20) + 1),
                    epoch.plus(20 + i, ChronoUnit.DAYS));
            bookers.add(new Booker(org, dog));
        }

        List<MeetingPoint> meetingPoints = new ArrayList<>();
        for (Spot spot : LYON_SPOTS) {
            meetingPoints.add(ensureMeetingPoint(lyonId, spot));
        }

        Set<String> existingTitles = new HashSet<>();
        for (Walk w : walkRepository.findAll()) {
            if (w.getTitle() != null) {
                existingTitles.add(w.getTitle().toLowerCase(Locale.ROOT));
            }
        }
        seedSixMonthWalks(
                lyonId,
                meetingPoints,
                encadrants,
                staffProfiles,
                indepProfiles,
                salaries,
                indeps,
                bookers,
                epoch,
                existingTitles);
        seedDirectMessages(owners, encadrants, salaries, indeps, epoch);
        seedMemberToMemberMessages(epoch);

        // Marqueur idempotent en fin de seed (évite un skip partiel si échec mid-run).
        upsertUser(MARKER_EMAIL, Set.of(Role.USER), "Seed", "History", lyonId, epoch.plus(1, ChronoUnit.DAYS));

        log.info(
                "Dense history seeded: {} encadrants, {} salariés, {} indeps, {} users, {} bookers.",
                encadrants.size(),
                salaries.size(),
                indeps.size(),
                owners.size(),
                bookers.size());
    }

    private List<User> seedCohort(
            String prefix, int count, Set<Role> roles, Long cityId, Instant epoch, boolean org) {
        List<User> users = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) {
            String email = String.format(Locale.ROOT, "%s%02d@barkwalk.fr", prefix, i);
            String first = FIRST_NAMES[Math.floorMod(prefix.hashCode() + i, FIRST_NAMES.length)];
            String last = LAST_NAMES[Math.floorMod(prefix.hashCode() * 31 + i, LAST_NAMES.length)];
            Instant created = epoch.plus((long) i * 2, ChronoUnit.DAYS);
            User user = upsertUser(email, roles, first, last, cityId, created);
            String phone = String.format(Locale.ROOT, "+3367%07d", Math.floorMod(prefix.hashCode(), 1_000_000) + i);
            String pseudo = prefix.substring(0, 1).toUpperCase(Locale.ROOT) + first + i;
            enrichProfile(user.getId(), phone, org ? "ACTIVE" : "NONE", org ? 8 + i : i % 5, pseudo);
            users.add(user);
        }
        return users;
    }

    private void seedSixMonthWalks(
            Long cityId,
            List<MeetingPoint> meetingPoints,
            List<User> encadrants,
            List<WalkerProfile> staffProfiles,
            List<WalkerProfile> indepProfiles,
            List<User> salaries,
            List<User> indeps,
            List<Booker> bookers,
            Instant epoch,
            Set<String> existingTitles) {
        // ~26 semaines × 3 balades passées + une quinzaine à venir.
        int pastWeeks = 26;
        int created = 0;
        for (int week = 0; week < pastWeeks; week++) {
            for (int slot = 0; slot < 3; slot++) {
                int dayOffset = week * 7 + slot * 2;
                Instant startsAt = epoch.plus(dayOffset, ChronoUnit.DAYS).plus(9 + slot, ChronoUnit.HOURS);
                String title = TITLE_PREFIX + String.format(Locale.ROOT, "S%02d-%d", week + 1, slot + 1);
                if (existingTitles.contains(title.toLowerCase(Locale.ROOT))) {
                    continue;
                }
                String walkType = WALK_TYPES[(week + slot) % WALK_TYPES.length];
                MeetingPoint mp = meetingPoints.get((week + slot) % meetingPoints.size());
                User organizer;
                Long walkerId = null;
                if ("COMMUNITY".equals(walkType)) {
                    organizer = encadrants.get((week + slot) % encadrants.size());
                } else if ("INDEP_GUIDED".equals(walkType)) {
                    int idx = (week + slot) % indeps.size();
                    organizer = indeps.get(idx);
                    walkerId = indepProfiles.get(idx).getId();
                } else {
                    int idx = (week + slot) % salaries.size();
                    organizer = salaries.get(idx);
                    walkerId = staffProfiles.get(idx).getId();
                }
                int duration = 45 + (slot * 15);
                String terrain = TERRAINS[(week + slot) % TERRAINS.length];
                int elevation = 15 + (week % 8) * 20;
                Walk walk = createCompletedWalk(
                        cityId,
                        mp,
                        title,
                        "Balade historique semaine " + (week + 1) + " — créneau " + (slot + 1) + ".",
                        walkType,
                        organizer.getId(),
                        walkerId,
                        startsAt,
                        duration,
                        elevation,
                        terrain,
                        6 + (slot % 3),
                        "COMMUNITY".equals(walkType) ? 0 : 1200 + slot * 200,
                        "COMMUNITY".equals(walkType) ? 0 : 1800 + slot * 200);
                fillWalkActivity(walk, bookers, week, slot, true);
                existingTitles.add(title.toLowerCase(Locale.ROOT));
                created++;
            }
        }

        // Balades futures (2 prochaines semaines).
        Instant now = Instant.now();
        for (int i = 0; i < 14; i++) {
            String title = TITLE_PREFIX + String.format(Locale.ROOT, "avenir-%02d", i + 1);
            if (existingTitles.contains(title.toLowerCase(Locale.ROOT))) {
                continue;
            }
            Instant startsAt = now.plus(i + 1L, ChronoUnit.DAYS).plus(10, ChronoUnit.HOURS);
            String walkType = WALK_TYPES[i % WALK_TYPES.length];
            MeetingPoint mp = meetingPoints.get(i % meetingPoints.size());
            User organizer;
            Long walkerId = null;
            if ("COMMUNITY".equals(walkType)) {
                organizer = encadrants.get(i % encadrants.size());
            } else if ("INDEP_GUIDED".equals(walkType)) {
                int idx = i % indeps.size();
                organizer = indeps.get(idx);
                walkerId = indepProfiles.get(idx).getId();
            } else {
                int idx = i % salaries.size();
                organizer = salaries.get(idx);
                walkerId = staffProfiles.get(idx).getId();
            }
            Walk walk = createPublishedWalk(
                    cityId,
                    mp,
                    title,
                    "Créneau à venir pour tests catalogue / réservation.",
                    walkType,
                    organizer.getId(),
                    walkerId,
                    startsAt,
                    50 + (i % 3) * 10,
                    30 + i * 5,
                    TERRAINS[i % TERRAINS.length],
                    8,
                    "COMMUNITY".equals(walkType) ? 0 : 1400,
                    "COMMUNITY".equals(walkType) ? 0 : 2000);
            fillWalkActivity(walk, bookers, i, 0, false);
            existingTitles.add(title.toLowerCase(Locale.ROOT));
            created++;
        }
        log.info("Dense history walks created/kept this run: {}", created);
    }

    private void fillWalkActivity(Walk walk, List<Booker> bookers, int week, int slot, boolean past) {
        messagingService.ensureWalkThread(walk);
        int n = Math.min(walk.getCapacity(), 2 + ((week + slot) % 4));
        List<Booker> picked = pickBookers(bookers, n, week * 3 + slot);
        boolean community = "COMMUNITY".equals(walk.getWalkType());
        Instant base = walk.getStartsAt().minus(2, ChronoUnit.DAYS);

        for (int i = 0; i < picked.size(); i++) {
            Booker b = picked.get(i);
            String status = past ? "COMPLETED" : "CONFIRMED";
            // Quelques annulations / paiements en attente sur le futur.
            if (!past && i == picked.size() - 1 && week % 5 == 0) {
                status = "PENDING_PAYMENT";
            }
            ensureBooking(walk, b, status, community, walk.getPriceCents(), base.plus(i, ChronoUnit.HOURS));
            messagingService.addMemberToWalkThread(walk.getId(), b.user().getId());
        }

        // Messages sur le fil de balade.
        Conversation conv = conversationRepository
                .findByWalkIdAndConversationType(walk.getId(), "WALK")
                .orElse(null);
        if (conv != null) {
            List<Long> speakers = new ArrayList<>();
            if (walk.getOrganizerUserId() != null) {
                speakers.add(walk.getOrganizerUserId());
            }
            for (Booker b : picked) {
                speakers.add(b.user().getId());
            }
            int msgCount = past ? 3 + (slot % 3) : 1 + (week % 2);
            for (int m = 0; m < msgCount; m++) {
                Long sender = speakers.get(m % speakers.size());
                Instant at = walk.getStartsAt().minus(36 - m * 4L, ChronoUnit.HOURS);
                if (!past) {
                    at = Instant.now().minus(m + 1L, ChronoUnit.HOURS);
                }
                ensureMessage(conv.getId(), sender, CHAT_SNIPPETS[(week + slot + m) % CHAT_SNIPPETS.length], at);
            }
        }

        if (past) {
            for (int i = 0; i < Math.min(picked.size(), 2 + (slot % 2)); i++) {
                Booker b = picked.get(i);
                ensureRating(
                        walk.getId(),
                        b.user().getId(),
                        3 + ((week + i) % 3),
                        RATING_COMMENTS[(week + i) % RATING_COMMENTS.length],
                        walk.getCompletedAt() != null
                                ? walk.getCompletedAt().plus(1, ChronoUnit.DAYS)
                                : walk.getStartsAt().plus(2, ChronoUnit.DAYS));
            }
        }
    }

    private void seedDirectMessages(
            List<User> owners, List<User> encadrants, List<User> salaries, List<User> indeps, Instant epoch) {
        for (int i = 0; i < 12; i++) {
            User a = owners.get(i % owners.size());
            User b;
            if (i % 3 == 0) {
                b = encadrants.get(i % encadrants.size());
            } else if (i % 3 == 1) {
                b = salaries.get(i % salaries.size());
            } else {
                b = indeps.get(i % indeps.size());
            }
            if (a.getId().equals(b.getId())) {
                continue;
            }
            Conversation dm = ensureDirect(a.getId(), b.getId(), epoch.plus(30 + i * 5L, ChronoUnit.DAYS));
            Instant t0 = epoch.plus(40 + i * 5L, ChronoUnit.DAYS);
            ensureMessage(dm.getId(), a.getId(), "Salut ! Dispo pour une balade bientôt ?", t0);
            ensureMessage(dm.getId(), b.getId(), "Oui, je regarde les créneaux de la semaine.", t0.plus(2, ChronoUnit.HOURS));
            ensureMessage(dm.getId(), a.getId(), "Parfait, merci 🙏", t0.plus(5, ChronoUnit.HOURS));
        }
    }

    /** Conversations privées entre adhérents (MEMBER / COMMUNITY_ORG), réparties sur ~6 mois. */
    private void seedMemberToMemberMessages(Instant epoch) {
        List<User> members = userRepository.findAll().stream()
                .filter(u -> !u.isDeleted() && u.isEnabled())
                .filter(u -> u.getRoles().contains(Role.MEMBER) || u.getRoles().contains(Role.COMMUNITY_ORG))
                .filter(u -> !MARKER_EMAIL.equalsIgnoreCase(u.getEmail()))
                .sorted((a, b) -> Long.compare(a.getId(), b.getId()))
                .toList();
        if (members.size() < 2) {
            log.warn("Not enough members to seed DMs (found {}).", members.size());
            return;
        }

        int pairs = Math.min(40, members.size() * 2);
        int createdThreads = 0;
        for (int i = 0; i < pairs; i++) {
            User a = members.get(i % members.size());
            User b = members.get((i * 3 + 5) % members.size());
            if (a.getId().equals(b.getId())) {
                continue;
            }
            // Évite les doublons A↔B / B↔A dans la boucle.
            if (a.getId() > b.getId()) {
                User tmp = a;
                a = b;
                b = tmp;
            }
            Conversation dm = ensureDirect(a.getId(), b.getId(), epoch.plus(15 + i * 3L, ChronoUnit.DAYS));
            Instant t0 = epoch.plus(20 + i * 4L, ChronoUnit.DAYS).plus(i % 10, ChronoUnit.HOURS);
            String opener = MEMBER_DM_OPENERS[i % MEMBER_DM_OPENERS.length] + " [" + a.getId() + "→" + b.getId() + "]";
            String reply = MEMBER_DM_REPLIES[i % MEMBER_DM_REPLIES.length];
            String closer = MEMBER_DM_CLOSERS[i % MEMBER_DM_CLOSERS.length];
            boolean wasEmpty = messageRepository.findByConversationIdOrderByCreatedAtAsc(dm.getId()).isEmpty();
            ensureMessage(dm.getId(), a.getId(), opener, t0);
            ensureMessage(dm.getId(), b.getId(), reply, t0.plus(90, ChronoUnit.MINUTES));
            ensureMessage(dm.getId(), a.getId(), closer, t0.plus(3, ChronoUnit.HOURS));
            // Fil un peu plus long sur 1 conversation sur 3.
            if (i % 3 == 0) {
                ensureMessage(
                        dm.getId(),
                        b.getId(),
                        MEMBER_DM_REPLIES[(i + 2) % MEMBER_DM_REPLIES.length],
                        t0.plus(1, ChronoUnit.DAYS));
                ensureMessage(
                        dm.getId(),
                        a.getId(),
                        MEMBER_DM_CLOSERS[(i + 1) % MEMBER_DM_CLOSERS.length],
                        t0.plus(26, ChronoUnit.HOURS));
            }
            if (wasEmpty) {
                createdThreads++;
            }
        }
        log.info("Member-to-member DMs topped up: {} members, ~{} threads touched.", members.size(), createdThreads);
    }

    private List<Booker> pickBookers(List<Booker> all, int n, int seed) {
        List<Booker> out = new ArrayList<>(n);
        if (all.isEmpty() || n <= 0) {
            return out;
        }
        Set<Long> usedDogs = new HashSet<>();
        for (int i = 0; i < all.size() && out.size() < n; i++) {
            Booker b = all.get(Math.floorMod(seed + i * 7, all.size()));
            if (usedDogs.add(b.dog().getId())) {
                out.add(b);
            }
        }
        return out;
    }

    private Walk createCompletedWalk(
            Long cityId,
            MeetingPoint mp,
            String title,
            String description,
            String walkType,
            Long organizerUserId,
            Long walkerId,
            Instant startsAt,
            int durationMinutes,
            int elevation,
            String terrain,
            int capacity,
            int priceCents,
            int nonMemberPriceCents) {
        Walk walk = baseWalk(
                cityId,
                mp,
                title,
                description,
                walkType,
                organizerUserId,
                walkerId,
                startsAt,
                durationMinutes,
                elevation,
                terrain,
                capacity,
                priceCents,
                nonMemberPriceCents);
        Instant end = startsAt.plus(durationMinutes, ChronoUnit.MINUTES);
        walk.setStatus("COMPLETED");
        walk.setStartedAt(startsAt);
        walk.setCompletedAt(end);
        walk.setArchivedAt(end);
        walk.setAttendanceValidatedAt(end.plus(20, ChronoUnit.MINUTES));
        walk.setRouteGeojson(demoRouteAround(mp.getLat(), mp.getLng()));
        return walkRepository.save(walk);
    }

    private Walk createPublishedWalk(
            Long cityId,
            MeetingPoint mp,
            String title,
            String description,
            String walkType,
            Long organizerUserId,
            Long walkerId,
            Instant startsAt,
            int durationMinutes,
            int elevation,
            String terrain,
            int capacity,
            int priceCents,
            int nonMemberPriceCents) {
        Walk walk = baseWalk(
                cityId,
                mp,
                title,
                description,
                walkType,
                organizerUserId,
                walkerId,
                startsAt,
                durationMinutes,
                elevation,
                terrain,
                capacity,
                priceCents,
                nonMemberPriceCents);
        walk.setStatus("PUBLISHED");
        walk.setStartedAt(null);
        walk.setCompletedAt(null);
        walk.setArchivedAt(null);
        walk.setRouteGeojson(demoRouteAround(mp.getLat(), mp.getLng()));
        Walk saved = walkRepository.save(walk);
        messagingService.ensureWalkThread(saved);
        return saved;
    }

    private Walk baseWalk(
            Long cityId,
            MeetingPoint mp,
            String title,
            String description,
            String walkType,
            Long organizerUserId,
            Long walkerId,
            Instant startsAt,
            int durationMinutes,
            int elevation,
            String terrain,
            int capacity,
            int priceCents,
            int nonMemberPriceCents) {
        int elev = difficultyCalculator.normalizeElevation(elevation);
        String terr = difficultyCalculator.normalizeTerrain(terrain);
        Walk walk = new Walk();
        walk.setCityId(cityId);
        walk.setMeetingPointId(mp.getId());
        walk.setWalkType(walkType);
        walk.setTitle(title);
        walk.setDescription(description);
        walk.setStartsAt(startsAt);
        walk.setDurationMinutes(durationMinutes);
        walk.setElevationGainM(elev);
        walk.setTerrainType(terr);
        walk.setDifficultyLevel(difficultyCalculator.compute(durationMinutes, elev, terr));
        walk.setCapacity(capacity);
        walk.setPriceCents(Math.max(0, priceCents));
        walk.setNonMemberPriceCents(nonMemberPriceCents > 0 ? nonMemberPriceCents : null);
        walk.setOrganizerUserId(organizerUserId);
        walk.setWalkerId(walkerId);
        walk.setAcceptedSizes(new String[] {"TINY", "SMALL", "MEDIUM", "LARGE", "GIANT"});
        walk.setAcceptedEnergy(new String[] {"VERY_LOW", "LOW", "MEDIUM", "HIGH", "VERY_HIGH"});
        walk.setMinSociabilityDogs("COMMUNITY".equals(walkType) ? null : "AVERAGE");
        walk.setRouteHint("Boucle démo ~3–5 km");
        walk.setUpdatedAt(Instant.now());
        return walk;
    }

    private void ensureBooking(
            Walk walk, Booker booker, String status, boolean communityAck, int priceCents, Instant createdAt) {
        List<Booking> forDog = bookingRepository.findByWalkId(walk.getId()).stream()
                .filter(b -> booker.dog().getId().equals(b.getDogId()))
                .toList();
        Booking booking = forDog.stream()
                .filter(b -> !"CANCELLED_FREE".equals(b.getStatus()) && !"CANCELLED_LATE".equals(b.getStatus()))
                .findFirst()
                .orElseGet(() -> forDog.isEmpty() ? new Booking() : forDog.getFirst());
        booking.setWalkId(walk.getId());
        booking.setUserId(booker.user().getId());
        booking.setDogId(booker.dog().getId());
        booking.setStatus(status);
        booking.setCommunityAck(communityAck);
        booking.setTrial(false);
        booking.setCancelledAt(null);
        booking.setCancelledByUserId(null);
        booking.setCancelledByRole(null);
        booking.setCancellationReason(null);
        booking.setPriceCents(Math.max(0, priceCents));
        booking.setCountsTowardOrgThreshold(true);
        booking.setCountsTowardMembershipQuota("CONFIRMED".equals(status) || "COMPLETED".equals(status));
        booking.setCreatedAt(createdAt);
        if ("CONFIRMED".equals(status) || "COMPLETED".equals(status)) {
            booking.setConfirmedAt(createdAt.plus(1, ChronoUnit.HOURS));
            booking.setPaymentExpiresAt(null);
            booking.setPaymentRequired(false);
        } else if ("PENDING_PAYMENT".equals(status)) {
            booking.setConfirmedAt(null);
            booking.setPaymentExpiresAt(Instant.now().plus(30, ChronoUnit.MINUTES));
            booking.setPaymentRequired(true);
        } else {
            booking.setPaymentRequired(priceCents > 0);
        }
        bookingRepository.saveAndFlush(booking);
    }

    private void ensureMessage(Long conversationId, Long senderId, String body, Instant at) {
        boolean exists = messageRepository.findByConversationIdOrderByCreatedAtAsc(conversationId).stream()
                .anyMatch(m -> senderId.equals(m.getSenderId()) && body.equals(m.getBody()));
        if (exists) {
            return;
        }
        Message message = new Message();
        message.setConversationId(conversationId);
        message.setSenderId(senderId);
        message.setBody(body);
        message.setCreatedAt(at);
        messageRepository.save(message);
        addMemberIfAbsent(conversationId, senderId);
    }

    private void ensureRating(Long walkId, Long userId, int rating, String comment, Instant at) {
        if (walkRatingRepository.existsByWalkIdAndUserId(walkId, userId)) {
            return;
        }
        WalkRating wr = new WalkRating();
        wr.setWalkId(walkId);
        wr.setUserId(userId);
        wr.setRating(Math.max(1, Math.min(5, rating)));
        wr.setComment(comment);
        wr.setCreatedAt(at);
        wr.setUpdatedAt(at);
        walkRatingRepository.save(wr);
    }

    private Conversation ensureDirect(Long userA, Long userB, Instant createdHint) {
        List<Conversation> existing = conversationRepository.findDirectBetween(userA, userB);
        if (!existing.isEmpty()) {
            return existing.getFirst();
        }
        Conversation conversation = new Conversation();
        conversation.setConversationType("DIRECT");
        conversation.setWalkId(null);
        conversation = conversationRepository.save(conversation);
        addMemberIfAbsent(conversation.getId(), userA);
        addMemberIfAbsent(conversation.getId(), userB);
        return conversation;
    }

    private void addMemberIfAbsent(Long conversationId, Long userId) {
        if (memberRepository.existsByConversationIdAndUserId(conversationId, userId)) {
            return;
        }
        ConversationMember member = new ConversationMember();
        member.setConversationId(conversationId);
        member.setUserId(userId);
        member.setLastReadAt(Instant.now());
        memberRepository.save(member);
    }

    private User upsertUser(
            String email, Set<Role> roles, String firstName, String lastName, Long cityId, Instant createdAt) {
        User user = userRepository.findByEmailIgnoreCase(email).orElseGet(User::new);
        boolean isNew = user.getId() == null;
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(PASSWORD));
        user.setEmailVerified(true);
        user.setEnabled(true);
        user.setDeleted(false);
        user.setRoles(new HashSet<>(roles));
        user.setUpdatedAt(Instant.now());
        if (isNew) {
            user.setCreatedAt(createdAt);
        }
        user = userRepository.save(user);

        Profile profile = profileRepository.findById(user.getId()).orElseGet(Profile::new);
        profile.setUserId(user.getId());
        profile.setFirstName(firstName);
        profile.setLastName(lastName);
        if (profile.getCityId() == null) {
            profile.setCityId(cityId);
        }
        if (profile.getReviewStatus() == null || profile.getReviewStatus().isBlank()) {
            profile.setReviewStatus("VALIDATED");
        }
        profile.setUpdatedAt(Instant.now());
        profileRepository.save(profile);
        return user;
    }

    private void enrichProfile(Long userId, String phone, String communityOrgStatus, int completedWalks, String pseudo) {
        Profile profile = profileRepository.findById(userId).orElseThrow();
        profile.setPhone(phone);
        profile.setCommunityOrgStatus(communityOrgStatus);
        profile.setCompletedWalksCount(Math.max(profile.getCompletedWalksCount(), completedWalks));
        if (pseudo != null && !pseudo.isBlank()) {
            profile.setPseudo(pseudo);
        }
        if (profile.getReviewStatus() == null || profile.getReviewStatus().isBlank()) {
            profile.setReviewStatus("VALIDATED");
        }
        profile.setUpdatedAt(Instant.now());
        profileRepository.save(profile);
    }

    private void enrichOrgStatus(Long userId, String status, int completedWalks) {
        Profile profile = profileRepository.findById(userId).orElseThrow();
        profile.setCommunityOrgStatus(status);
        profile.setCompletedWalksCount(Math.max(profile.getCompletedWalksCount(), completedWalks));
        profile.setUpdatedAt(Instant.now());
        profileRepository.save(profile);
    }

    private void enrichCompletedWalks(Long userId, int completedWalks) {
        Profile profile = profileRepository.findById(userId).orElseThrow();
        profile.setCompletedWalksCount(Math.max(profile.getCompletedWalksCount(), completedWalks));
        profile.setUpdatedAt(Instant.now());
        profileRepository.save(profile);
    }

    private Dog ensureDog(
            Long ownerId,
            String name,
            String breed,
            String size,
            String energy,
            String sociability,
            String avatarKey,
            Instant createdHint) {
        Optional<Dog> existing = dogRepository.findByOwnerIdOrderByNameAsc(ownerId).stream()
                .filter(d -> name.equalsIgnoreCase(d.getName()))
                .findFirst();
        if (existing.isPresent()) {
            Dog dog = existing.get();
            dog.setBreed(breed);
            dog.setSizeCategory(size);
            dog.setEnergyLevel(energy);
            dog.setSociabilityDogs(sociability);
            dog.setSociabilityHumans(sociability);
            dog.setAvatarKey(avatarKey);
            dog.setDossierStatus("VALIDATED");
            dog.setUpdatedAt(Instant.now());
            Dog saved = dogRepository.save(dog);
            ensureValidatedRequiredDocs(saved);
            return saved;
        }
        Dog dog = new Dog();
        dog.setOwnerId(ownerId);
        dog.setName(name);
        dog.setBreed(breed);
        dog.setBirthDate(LocalDate.of(2019 + Math.floorMod(name.hashCode(), 5), 3, 10));
        dog.setSex(Math.floorMod(name.hashCode(), 2) == 0 ? "MALE" : "FEMALE");
        dog.setSterilized(true);
        dog.setWeightKg(weightForSize(size));
        dog.setSizeCategory(size);
        dog.setEnergyLevel(energy);
        dog.setSociabilityDogs(sociability);
        dog.setSociabilityHumans(sociability);
        dog.setAvatarKey(avatarKey);
        dog.setDossierStatus("VALIDATED");
        Dog saved = dogRepository.save(dog);
        ensureValidatedRequiredDocs(saved);
        return saved;
    }

    private static BigDecimal weightForSize(String size) {
        return switch (size) {
            case "TINY" -> new BigDecimal("3.50");
            case "SMALL" -> new BigDecimal("7.50");
            case "MEDIUM" -> new BigDecimal("18.00");
            case "GIANT" -> new BigDecimal("45.00");
            default -> new BigDecimal("28.50");
        };
    }

    private void ensureValidatedRequiredDocs(Dog dog) {
        var existing = dogDocumentRepository.findByDogId(dog.getId());
        for (String type : DogDossierService.REQUIRED_DOC_TYPES) {
            boolean present = existing.stream().anyMatch(d -> type.equals(d.getDocType()));
            if (present) {
                continue;
            }
            DogDocument doc = new DogDocument();
            doc.setDogId(dog.getId());
            doc.setDocType(type);
            doc.setStorageKey("demo/dogs/" + dog.getId() + "/" + type.toLowerCase(Locale.ROOT) + "-validated.pdf");
            doc.setExpiresAt(LocalDate.now().plusYears(1));
            doc.setStatus("VALIDATED");
            dogDocumentRepository.save(doc);
        }
    }

    private void ensureActiveMembership(Long userId, Instant periodStart) {
        MembershipPlan monthly = planRepository.findByActiveTrue().stream()
                .filter(p -> "MONTHLY".equals(p.getCode()))
                .findFirst()
                .orElse(null);
        if (monthly == null
                || membershipRepository
                        .findFirstByUserIdAndStatusOrderByCreatedAtDesc(userId, "ACTIVE")
                        .isPresent()) {
            return;
        }
        Membership membership = new Membership();
        membership.setUserId(userId);
        membership.setPlanId(monthly.getId());
        membership.setStatus("ACTIVE");
        membership.setCurrentPeriodStart(periodStart);
        membership.setCurrentPeriodEnd(periodStart.plus(30, ChronoUnit.DAYS));
        membershipRepository.save(membership);
    }

    private WalkerProfile ensureWalkerProfile(
            Long userId, String walkerType, String bio, BigDecimal rating, int ratingsCount, Instant charterAt) {
        return walkerProfileRepository.findByUserId(userId).orElseGet(() -> {
            WalkerProfile wp = new WalkerProfile();
            wp.setUserId(userId);
            wp.setWalkerType(walkerType);
            wp.setStatus("VALIDATED");
            wp.setBio(bio);
            wp.setAverageRating(rating);
            wp.setRatingsCount(ratingsCount);
            wp.setCharterSignedAt(charterAt);
            return walkerProfileRepository.save(wp);
        });
    }

    private void ensureIndepDocs(WalkerProfile indep, int index) {
        if (indep.getSiret() == null || indep.getSiret().isBlank()) {
            indep.setSiret(String.format(Locale.ROOT, "123456789%05d", 10000 + index));
        }
        if (indep.getRcProKey() == null || indep.getRcProKey().isBlank()) {
            indep.setRcProKey("demo/walkers/" + indep.getUserId() + "/rcpro-validated.pdf");
        }
        if (indep.getRcProExpiresAt() == null || indep.getRcProExpiresAt().isBefore(LocalDate.now())) {
            indep.setRcProExpiresAt(LocalDate.now().plusYears(1));
        }
        walkerProfileRepository.save(indep);
    }

    private MeetingPoint ensureMeetingPoint(Long cityId, Spot spot) {
        return meetingPointRepository.findByCityIdAndActiveTrue(cityId).stream()
                .filter(p -> p.getName().equalsIgnoreCase(spot.name()))
                .findFirst()
                .orElseGet(() -> {
                    MeetingPoint created = new MeetingPoint();
                    created.setCityId(cityId);
                    created.setName(spot.name());
                    created.setAddress(spot.address());
                    created.setLat(spot.lat());
                    created.setLng(spot.lng());
                    return meetingPointRepository.save(created);
                });
    }

    private static Map<String, Object> demoRouteAround(double lat, double lng) {
        Map<String, Object> geo = new LinkedHashMap<>();
        geo.put("type", "LineString");
        List<List<Double>> coords = new ArrayList<>();
        coords.add(List.of(lng, lat));
        coords.add(List.of(lng + 0.004, lat + 0.002));
        coords.add(List.of(lng + 0.006, lat - 0.001));
        coords.add(List.of(lng + 0.002, lat - 0.003));
        coords.add(List.of(lng, lat));
        geo.put("coordinates", coords);
        return geo;
    }
}
