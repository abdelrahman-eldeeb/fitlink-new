-- ═══════════════════════════════════════════════════════════════════════════
-- FitLink — complete baseline schema.
--
-- Snapshot of the local integration database (localhost:5434/fitlink_it) taken
-- 2026-10-02, at which point every migration through phase_cc had been
-- applied (the last ones: phase_bo booking lifecycle, phase_bp class
-- lifecycle, phase_bq external bookings, phase_br financial_transactions,
-- phase_bs package_session_used_at + package_visits, phase_bt payout holds +
-- payout_events, phase_bu FitLink Tokens, phase_bv package messaging, phase_bw banners,
-- phase_bx leaderboard_state, phase_by provider locations: coach_profiles
-- latitude/longitude + both location CHECKs, phase_bz object storage: the
-- files table + a *_file_id column beside each of the nine inline file columns,
-- phase_ca: rejected_at on coach_profiles and coach_certifications,
-- phase_cb: gym_tours + tour hotspot/initial-view columns,
-- phase_cc: client_profiles.avatar_key).
-- The 2026-09-30 cut added phase_bz, phase_ca and phase_cb; this one adds phase_cc. Structure only, so the Token store has no packages and token_settings
-- no row on a fresh database: admin adds packages, and the Token value falls
-- back to fitlink.tokens.default-value-egp (100) until admin sets one. Structure only — no
-- rows. fitlink_it was diffed against the dev database (deeebb) first and
-- matched it apart from how pg_dump prints equivalent CHECK constraints.
--
-- It replaces baseline_2026_09_30.sql (through phase_cb), which replaced
-- baseline_2026_09_29.sql (through phase_by), which replaced
-- baseline_2026_09_26.sql (through phase_bx), which replaced
-- baseline_2026_09_25.sql (through phase_bu), which replaced
-- baseline_2026_08_30.sql. This one is a straight pg_dump, not
-- amended by hand. It creates 98 tables; CI asserts the count after
-- loading it.
--
-- ── Use this INSTEAD OF the phase_* files, not before them ────────────────
--
-- A fresh environment runs this one file and nothing else. Do not follow it
-- with the phase_* files: many are not idempotent (unguarded ADD COLUMN, bare
-- CREATE TABLE / CREATE INDEX, ADD CONSTRAINT, which has no IF NOT EXISTS)
-- and replaying them on top of this schema fails immediately.
--
-- ── Why this file has to exist ────────────────────────────────────────────
--
-- The phase_* files begin at phase_g and are increments only. Nothing in this
-- directory ever creates users, bookings, payments, disputes,
-- availability_slots, client_packages or client_memberships, and
-- ddl-auto=validate means Hibernate will not fill the gap, so an empty
-- Postgres cannot be brought to a bootable state from the phase files alone.
--
-- The phase_* files are kept as history: they record why each change was made,
-- which this mechanical dump cannot. Read them, do not run them.
--
-- ── Applying it ───────────────────────────────────────────────────────────
--
--   createdb -h <host> -p <port> -U <user> <dbname>
--   psql -h <host> -p <port> -U <user> -d <dbname> -v ON_ERROR_STOP=1 \
--        -f baseline_2026_09_29.sql
--
-- Then, before the application will boot, set the secrets that live outside
-- the schema — at minimum fitlink.qr.signing-key (openssl rand -base64 32).
-- Every environment needs its OWN key; rotating it invalidates every
-- outstanding QR at once, which is the intended emergency lever.
--
-- Verify by booting against the new database: ddl-auto=validate means a clean
-- start is itself the proof that every entity matches this schema.
--
-- ── Maintaining it ────────────────────────────────────────────────────────
--
-- New schema changes still go in a new phase_* file, applied to existing
-- databases in order. When the tail of phase files since this cut-off grows,
-- re-dump rather than hand-patch (hand-patching is how the previous baseline
-- fell five migrations behind CI without anyone noticing), save it under the
-- new date, and point .github/workflows/build.yml at it:
--
--   pg_dump -h localhost -p 5434 -d fitlink_it \
--           --schema-only --no-owner --no-privileges \
--     | grep -vE '^\\(restrict|unrestrict) '
--
-- The \restrict / \unrestrict lines pg_dump 18 emits are removed: they are
-- psql meta-commands unknown to clients older than 18 and would abort the
-- restore there. The dump has no CREATE EXTENSION (the schema uses none) and,
-- with --no-owner / --no-privileges, no OWNER TO or GRANT, so it loads as any
-- role into any database.
-- ═══════════════════════════════════════════════════════════════════════════
--
-- PostgreSQL database dump
--


-- Dumped from database version 18.4 (Postgres.app)
-- Dumped by pg_dump version 18.4 (Postgres.app)

SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET transaction_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

--
-- Name: payout_events_append_only(); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.payout_events_append_only() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    RAISE EXCEPTION 'payout_events is append-only';
END;
$$;


--
-- Name: token_ledger_append_only(); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.token_ledger_append_only() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    RAISE EXCEPTION '% is append-only', TG_TABLE_NAME;
END;
$$;


SET default_tablespace = '';

SET default_table_access_method = heap;

--
-- Name: appeals; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.appeals (
    id bigint NOT NULL,
    user_id bigint NOT NULL,
    reason character varying(1000) NOT NULL,
    status character varying(10) DEFAULT 'PENDING'::character varying NOT NULL,
    admin_notes character varying(500),
    submitted_at timestamp without time zone DEFAULT now() NOT NULL,
    responded_at timestamp without time zone,
    suspension_reason character varying(500),
    CONSTRAINT appeals_status_check CHECK (((status)::text = ANY (ARRAY['PENDING'::text, 'APPROVED'::text, 'REJECTED'::text, 'CLOSED'::text])))
);


--
-- Name: appeals_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.appeals_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: appeals_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.appeals_id_seq OWNED BY public.appeals.id;


--
-- Name: auth_sessions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.auth_sessions (
    id bigint NOT NULL,
    token_hash character varying(64) NOT NULL,
    user_id bigint NOT NULL,
    issued_at timestamp without time zone DEFAULT now() NOT NULL,
    expires_at timestamp without time zone NOT NULL,
    last_used_at timestamp without time zone,
    revoked_at timestamp without time zone,
    revoked_reason character varying(200),
    user_agent character varying(300),
    client_ip character varying(64)
);


--
-- Name: auth_sessions_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.auth_sessions_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: auth_sessions_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.auth_sessions_id_seq OWNED BY public.auth_sessions.id;


--
-- Name: availability_slots; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.availability_slots (
    id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    slot_date date NOT NULL,
    start_time time without time zone NOT NULL,
    end_time time without time zone NOT NULL,
    is_booked boolean DEFAULT false NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    max_clients integer DEFAULT 1 NOT NULL,
    delivery_mode character varying(20) DEFAULT 'IN_PERSON'::character varying NOT NULL,
    CONSTRAINT chk_availability_slots_delivery_mode CHECK (((delivery_mode)::text = ANY (ARRAY[('ONLINE'::character varying)::text, ('IN_PERSON'::character varying)::text]))),
    CONSTRAINT chk_availability_slots_time CHECK ((end_time > start_time))
);


--
-- Name: availability_slots_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.availability_slots_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: availability_slots_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.availability_slots_id_seq OWNED BY public.availability_slots.id;


--
-- Name: banners; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.banners (
    id bigint NOT NULL,
    audience character varying(10) NOT NULL,
    title character varying(80) NOT NULL,
    description character varying(200),
    image text,
    cta_text character varying(30),
    destination_type character varying(30) NOT NULL,
    destination_id bigint,
    display_order integer NOT NULL,
    status character varying(10) NOT NULL,
    starts_at timestamp without time zone,
    ends_at timestamp without time zone,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    language character varying(2) DEFAULT 'EN'::character varying NOT NULL,
    image_file_id uuid,
    CONSTRAINT chk_banners_audience CHECK (((audience)::text = ANY ((ARRAY['CLIENT'::character varying, 'COACH'::character varying, 'GYM'::character varying])::text[]))),
    CONSTRAINT chk_banners_image CHECK (((image IS NOT NULL) OR (image_file_id IS NOT NULL))),
    CONSTRAINT chk_banners_language CHECK (((language)::text = ANY ((ARRAY['EN'::character varying, 'AR'::character varying])::text[]))),
    CONSTRAINT chk_banners_order CHECK ((display_order >= 1)),
    CONSTRAINT chk_banners_status CHECK (((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'INACTIVE'::character varying])::text[]))),
    CONSTRAINT chk_banners_window CHECK (((starts_at IS NULL) OR (ends_at IS NULL) OR (ends_at >= starts_at)))
);


--
-- Name: banners_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.banners_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: banners_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.banners_id_seq OWNED BY public.banners.id;


--
-- Name: booking_status_changes; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.booking_status_changes (
    id bigint NOT NULL,
    booking_id bigint,
    from_status character varying(12) NOT NULL,
    to_status character varying(12) NOT NULL,
    actor_user_id bigint,
    reason character varying(500),
    changed_at timestamp without time zone DEFAULT now() NOT NULL,
    class_registration_id bigint,
    CONSTRAINT chk_status_change_one_subject CHECK (((booking_id IS NULL) <> (class_registration_id IS NULL)))
);


--
-- Name: booking_status_changes_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.booking_status_changes_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: booking_status_changes_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.booking_status_changes_id_seq OWNED BY public.booking_status_changes.id;


--
-- Name: bookings; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.bookings (
    id bigint NOT NULL,
    client_profile_id bigint,
    coach_profile_id bigint NOT NULL,
    availability_slot_id bigint NOT NULL,
    session_type character varying(20) NOT NULL,
    status character varying(20) DEFAULT 'CONFIRMED'::character varying NOT NULL,
    scheduled_start timestamp without time zone NOT NULL,
    scheduled_end timestamp without time zone NOT NULL,
    price numeric(10,2) NOT NULL,
    google_calendar_event_id character varying(255),
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    session_type_id bigint,
    completed_by character varying(10),
    client_package_id bigint,
    coach_assignment_pending boolean DEFAULT false NOT NULL,
    client_membership_id bigint,
    reminder_sent_at timestamp without time zone,
    payment_method character varying(12),
    payment_confirmation_status character varying(20) DEFAULT 'CONFIRMED'::character varying NOT NULL,
    attended_at timestamp without time zone,
    completed_at timestamp without time zone,
    cancelled_at timestamp without time zone,
    cancelled_by character varying(10),
    no_show_at timestamp without time zone,
    package_session_forfeited boolean DEFAULT false NOT NULL,
    admin_refunded_at timestamp without time zone,
    admin_refund_amount numeric(10,2),
    booking_source character varying(10) DEFAULT 'FITLINK'::character varying NOT NULL,
    external_client_name character varying(100),
    external_client_phone character varying(20),
    package_session_used_at timestamp without time zone,
    CONSTRAINT bookings_completed_by_check CHECK (((completed_by IS NULL) OR ((completed_by)::text = ANY (ARRAY['COACH'::text, 'CLIENT'::text, 'SYSTEM'::text, 'ADMIN'::text])))),
    CONSTRAINT bookings_price_check CHECK ((price >= (0)::numeric)),
    CONSTRAINT bookings_session_type_check CHECK (((session_type)::text = ANY (ARRAY[('IN_PERSON'::character varying)::text, ('ONLINE'::character varying)::text, ('INDIVIDUAL'::character varying)::text, ('ASSESSMENT_IN_PERSON'::character varying)::text, ('ASSESSMENT_ONLINE'::character varying)::text]))),
    CONSTRAINT bookings_status_check CHECK (((status)::text = ANY (ARRAY['CONFIRMED'::text, 'CANCELLED'::text, 'COMPLETED'::text, 'NO_SHOW'::text]))),
    CONSTRAINT chk_bookings_cancelled_by CHECK (((cancelled_by IS NULL) OR ((cancelled_by)::text = ANY (ARRAY['CLIENT'::text, 'COACH'::text, 'ADMIN'::text, 'SYSTEM'::text])))),
    CONSTRAINT chk_bookings_payment_confirmation CHECK (((payment_confirmation_status)::text = ANY ((ARRAY['PENDING'::character varying, 'CONFIRMED'::character varying, 'REJECTED'::character varying, 'NOT_APPLICABLE'::character varying])::text[]))),
    CONSTRAINT chk_bookings_source_shape CHECK (((((booking_source)::text = 'FITLINK'::text) AND (client_profile_id IS NOT NULL) AND (external_client_name IS NULL) AND (external_client_phone IS NULL) AND ((payment_confirmation_status)::text <> 'NOT_APPLICABLE'::text)) OR (((booking_source)::text = 'EXTERNAL'::text) AND (client_profile_id IS NULL) AND (external_client_name IS NOT NULL) AND (external_client_phone IS NOT NULL) AND ((payment_confirmation_status)::text = 'NOT_APPLICABLE'::text) AND (payment_method IS NULL) AND (client_package_id IS NULL) AND (client_membership_id IS NULL) AND (price = (0)::numeric)))),
    CONSTRAINT chk_bookings_time CHECK ((scheduled_end > scheduled_start)),
    CONSTRAINT ck_bookings_payment_method CHECK (((payment_method IS NULL) OR ((payment_method)::text = ANY ((ARRAY['VISA'::character varying, 'TOKENS'::character varying, 'CASH'::character varying, 'CREDIT'::character varying, 'PACKAGE'::character varying, 'MEMBERSHIP'::character varying])::text[]))))
);


--
-- Name: bookings_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.bookings_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: bookings_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.bookings_id_seq OWNED BY public.bookings.id;


--
-- Name: class_issue_reports; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.class_issue_reports (
    id bigint NOT NULL,
    class_schedule_id bigint NOT NULL,
    gym_id bigint NOT NULL,
    reason character varying(1000) NOT NULL,
    status character varying(20) DEFAULT 'OPEN'::character varying NOT NULL,
    resolution_notes character varying(1000),
    created_at timestamp without time zone DEFAULT now(),
    resolved_at timestamp without time zone,
    CONSTRAINT class_issue_reports_status_check CHECK (((status)::text = ANY (ARRAY[('OPEN'::character varying)::text, ('RESOLVED'::character varying)::text])))
);


--
-- Name: class_issue_reports_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.class_issue_reports_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: class_issue_reports_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.class_issue_reports_id_seq OWNED BY public.class_issue_reports.id;


--
-- Name: class_registrations; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.class_registrations (
    id bigint NOT NULL,
    class_schedule_id bigint NOT NULL,
    client_profile_id bigint,
    status character varying(20) DEFAULT 'REGISTERED'::character varying NOT NULL,
    registered_at timestamp without time zone DEFAULT now() NOT NULL,
    payment_method character varying(10) DEFAULT 'VISA'::character varying,
    payment_confirmation_status character varying(20) DEFAULT 'CONFIRMED'::character varying NOT NULL,
    client_membership_id bigint,
    price_egp numeric(10,2),
    no_coach_refunded_at timestamp without time zone,
    attended_at timestamp without time zone,
    completed_at timestamp without time zone,
    completed_by character varying(10),
    cancelled_at timestamp without time zone,
    cancelled_by character varying(10),
    no_show_at timestamp without time zone,
    admin_refunded_at timestamp without time zone,
    admin_refund_amount numeric(10,2),
    booking_source character varying(10) DEFAULT 'FITLINK'::character varying NOT NULL,
    external_client_name character varying(100),
    external_client_phone character varying(20),
    CONSTRAINT chk_class_reg_cancelled_by CHECK (((cancelled_by IS NULL) OR ((cancelled_by)::text = ANY (ARRAY['CLIENT'::text, 'GYM'::text, 'ADMIN'::text, 'SYSTEM'::text])))),
    CONSTRAINT chk_class_reg_completed_by CHECK (((completed_by IS NULL) OR ((completed_by)::text = ANY (ARRAY['COACH'::text, 'GYM'::text, 'ADMIN'::text, 'SYSTEM'::text])))),
    CONSTRAINT chk_class_reg_membership_shape CHECK (((NOT ((payment_method)::text IS DISTINCT FROM 'MEMBERSHIP'::text)) = (client_membership_id IS NOT NULL))),
    CONSTRAINT chk_class_reg_payment_confirmation CHECK (((payment_confirmation_status)::text = ANY ((ARRAY['PENDING'::character varying, 'CONFIRMED'::character varying, 'REJECTED'::character varying, 'NOT_APPLICABLE'::character varying])::text[]))),
    CONSTRAINT chk_class_reg_payment_method CHECK (((payment_method)::text = ANY ((ARRAY['VISA'::character varying, 'TOKENS'::character varying, 'CASH'::character varying, 'MEMBERSHIP'::character varying])::text[]))),
    CONSTRAINT chk_class_reg_price_non_negative CHECK (((price_egp IS NULL) OR (price_egp >= (0)::numeric))),
    CONSTRAINT chk_class_reg_source_shape CHECK (((((booking_source)::text = 'FITLINK'::text) AND (client_profile_id IS NOT NULL) AND (payment_method IS NOT NULL) AND (external_client_name IS NULL) AND (external_client_phone IS NULL) AND ((payment_confirmation_status)::text <> 'NOT_APPLICABLE'::text)) OR (((booking_source)::text = 'EXTERNAL'::text) AND (client_profile_id IS NULL) AND (external_client_name IS NOT NULL) AND (external_client_phone IS NOT NULL) AND ((payment_confirmation_status)::text = 'NOT_APPLICABLE'::text) AND (payment_method IS NULL) AND (client_membership_id IS NULL) AND (COALESCE(price_egp, (0)::numeric) = (0)::numeric)))),
    CONSTRAINT class_registrations_status_check CHECK (((status)::text = ANY (ARRAY['REGISTERED'::text, 'CANCELLED'::text, 'COMPLETED'::text, 'NO_SHOW'::text, 'FULL'::text])))
);


--
-- Name: class_registrations_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.class_registrations_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: class_registrations_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.class_registrations_id_seq OWNED BY public.class_registrations.id;


--
-- Name: class_schedules; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.class_schedules (
    id bigint NOT NULL,
    gym_id bigint NOT NULL,
    coach_profile_id bigint,
    class_name character varying(150) NOT NULL,
    class_date date NOT NULL,
    start_time time without time zone NOT NULL,
    end_time time without time zone NOT NULL,
    total_slots integer NOT NULL,
    available_slots integer NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    session_type_id bigint,
    price_egp numeric(10,2) DEFAULT 0 NOT NULL,
    is_active boolean DEFAULT true NOT NULL,
    coach_assignment_status character varying(10),
    needs_new_coach boolean DEFAULT false NOT NULL,
    unassigned_suspended_coach_id bigint,
    cancelled_no_coach_at timestamp without time zone,
    CONSTRAINT chk_class_schedules_slots CHECK ((available_slots <= total_slots)),
    CONSTRAINT chk_class_schedules_time CHECK ((end_time > start_time)),
    CONSTRAINT ck_class_schedules_assignment_pairing CHECK ((((coach_profile_id IS NULL) AND (coach_assignment_status IS NULL)) OR ((coach_profile_id IS NOT NULL) AND (coach_assignment_status IS NOT NULL)))),
    CONSTRAINT ck_class_schedules_assignment_status CHECK (((coach_assignment_status IS NULL) OR ((coach_assignment_status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('ACCEPTED'::character varying)::text])))),
    CONSTRAINT ck_class_schedules_cancelled_no_coach CHECK (((cancelled_no_coach_at IS NULL) OR ((NOT is_active) AND needs_new_coach))),
    CONSTRAINT ck_class_schedules_needs_new_coach CHECK (((NOT needs_new_coach) OR (coach_profile_id IS NULL))),
    CONSTRAINT class_schedules_available_slots_check CHECK ((available_slots >= 0)),
    CONSTRAINT class_schedules_total_slots_check CHECK ((total_slots > 0))
);


--
-- Name: class_schedules_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.class_schedules_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: class_schedules_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.class_schedules_id_seq OWNED BY public.class_schedules.id;


--
-- Name: client_fitness_goals; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.client_fitness_goals (
    client_profile_id bigint NOT NULL,
    specialty_id bigint NOT NULL
);


--
-- Name: client_memberships; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.client_memberships (
    id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    membership_tier_id bigint NOT NULL,
    gym_id bigint NOT NULL,
    starts_at timestamp without time zone NOT NULL,
    expires_at timestamp without time zone NOT NULL,
    price_paid numeric(10,2) NOT NULL,
    purchased_at timestamp without time zone NOT NULL,
    payment_method character varying(10),
    payment_confirmation_status character varying(10) NOT NULL,
    settlement_status character varying(12) DEFAULT 'RELEASED'::character varying NOT NULL,
    released_at timestamp without time zone,
    payout_held_at timestamp without time zone,
    payout_held_by bigint,
    payout_hold_reason character varying(500),
    admin_refunded_amount numeric(10,2) DEFAULT 0 NOT NULL,
    CONSTRAINT ck_client_memberships_payment_confirmation CHECK (((payment_confirmation_status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('CONFIRMED'::character varying)::text, ('REJECTED'::character varying)::text]))),
    CONSTRAINT ck_client_memberships_payment_method CHECK (((payment_method IS NULL) OR ((payment_method)::text = ANY ((ARRAY['VISA'::character varying, 'TOKENS'::character varying, 'CASH'::character varying])::text[])))),
    CONSTRAINT ck_memberships_settlement_status CHECK (((settlement_status)::text = ANY (ARRAY[('HELD'::character varying)::text, ('RELEASED'::character varying)::text])))
);


--
-- Name: client_memberships_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.client_memberships_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: client_memberships_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.client_memberships_id_seq OWNED BY public.client_memberships.id;


--
-- Name: client_packages; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.client_packages (
    id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    coach_package_id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    sessions_remaining integer,
    expires_at timestamp without time zone,
    purchased_at timestamp without time zone NOT NULL,
    price_paid numeric(10,2) NOT NULL,
    coach_assignment_pending boolean DEFAULT false NOT NULL,
    payment_method character varying(10),
    payment_confirmation_status character varying(10) NOT NULL,
    CONSTRAINT ck_client_packages_payment_confirmation CHECK (((payment_confirmation_status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('CONFIRMED'::character varying)::text, ('REJECTED'::character varying)::text]))),
    CONSTRAINT ck_client_packages_payment_method CHECK (((payment_method IS NULL) OR ((payment_method)::text = ANY ((ARRAY['VISA'::character varying, 'TOKENS'::character varying, 'CASH'::character varying])::text[]))))
);


--
-- Name: client_packages_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.client_packages_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: client_packages_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.client_packages_id_seq OWNED BY public.client_packages.id;


--
-- Name: client_previous_trainers; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.client_previous_trainers (
    id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    coach_profile_id bigint,
    other_name character varying(150),
    CONSTRAINT ck_client_previous_trainers_one_source CHECK ((((coach_profile_id IS NOT NULL) AND (other_name IS NULL)) OR ((coach_profile_id IS NULL) AND (other_name IS NOT NULL))))
);


--
-- Name: client_previous_trainers_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.client_previous_trainers_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: client_previous_trainers_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.client_previous_trainers_id_seq OWNED BY public.client_previous_trainers.id;


--
-- Name: client_profiles; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.client_profiles (
    id bigint NOT NULL,
    user_id bigint NOT NULL,
    gender character varying(10),
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    credit_balance numeric(10,2) DEFAULT 0 NOT NULL,
    block_coach_inquiries boolean DEFAULT true NOT NULL,
    city character varying(100),
    referral_code character varying(20),
    loyalty_points integer DEFAULT 0 NOT NULL,
    no_show_strikes integer DEFAULT 0 NOT NULL,
    avatar_key character varying(32)
);


--
-- Name: client_profiles_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.client_profiles_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: client_profiles_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.client_profiles_id_seq OWNED BY public.client_profiles.id;


--
-- Name: client_training_gyms; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.client_training_gyms (
    id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    gym_id bigint,
    other_name character varying(150),
    CONSTRAINT ck_client_training_gyms_one_source CHECK ((((gym_id IS NOT NULL) AND (other_name IS NULL)) OR ((gym_id IS NULL) AND (other_name IS NOT NULL))))
);


--
-- Name: client_training_gyms_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.client_training_gyms_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: client_training_gyms_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.client_training_gyms_id_seq OWNED BY public.client_training_gyms.id;


--
-- Name: coach_applications; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.coach_applications (
    id bigint NOT NULL,
    gym_position_id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    status character varying(20) DEFAULT 'PENDING'::character varying NOT NULL,
    applied_at timestamp without time zone DEFAULT now() NOT NULL,
    responded_at timestamp without time zone,
    withdrawn_by_suspension boolean DEFAULT false NOT NULL,
    CONSTRAINT coach_applications_status_check CHECK (((status)::text = ANY (ARRAY['PENDING'::text, 'ACCEPTED'::text, 'REJECTED'::text, 'WITHDRAWN'::text])))
);


--
-- Name: coach_applications_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.coach_applications_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: coach_applications_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.coach_applications_id_seq OWNED BY public.coach_applications.id;


--
-- Name: coach_certifications; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.coach_certifications (
    id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    title character varying(200) DEFAULT 'Certification'::character varying NOT NULL,
    pdf_data text,
    status character varying(10) DEFAULT 'PENDING'::character varying NOT NULL,
    rejection_reason character varying(300),
    uploaded_at timestamp without time zone DEFAULT now() NOT NULL,
    kind character varying(20) DEFAULT 'TRAINING'::character varying NOT NULL,
    document_file_id uuid,
    rejected_at timestamp without time zone,
    CONSTRAINT chk_coach_certifications_document CHECK (((pdf_data IS NOT NULL) OR (document_file_id IS NOT NULL))),
    CONSTRAINT chk_coach_certifications_kind CHECK (((kind)::text = ANY (ARRAY[('TRAINING'::character varying)::text, ('NUTRITION'::character varying)::text]))),
    CONSTRAINT coach_certifications_status_check CHECK (((status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('APPROVED'::character varying)::text, ('REJECTED'::character varying)::text])))
);


--
-- Name: coach_certifications_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.coach_certifications_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: coach_certifications_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.coach_certifications_id_seq OWNED BY public.coach_certifications.id;


--
-- Name: coach_inquiries; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.coach_inquiries (
    id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    message character varying(500),
    status character varying(10) DEFAULT 'PENDING'::character varying NOT NULL,
    sent_at timestamp without time zone DEFAULT now() NOT NULL,
    responded_at timestamp without time zone
);


--
-- Name: coach_inquiries_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.coach_inquiries_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: coach_inquiries_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.coach_inquiries_id_seq OWNED BY public.coach_inquiries.id;


--
-- Name: coach_packages; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.coach_packages (
    id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    name character varying(150) NOT NULL,
    package_type character varying(20) NOT NULL,
    session_count integer,
    duration_days integer,
    price numeric(10,2) NOT NULL,
    is_active boolean DEFAULT true NOT NULL,
    created_at timestamp without time zone NOT NULL,
    includes_diet_plan boolean DEFAULT false NOT NULL,
    delivery_mode character varying(12) DEFAULT 'IN_PERSON'::character varying NOT NULL,
    CONSTRAINT chk_coach_packages_type_fields CHECK (((((package_type)::text = 'SESSION_COUNT'::text) AND (session_count IS NOT NULL) AND (duration_days IS NULL)) OR (((package_type)::text = 'TIME_BASED'::text) AND (duration_days IS NOT NULL) AND (session_count IS NULL)))),
    CONSTRAINT ck_coach_packages_delivery_mode CHECK (((delivery_mode)::text = ANY ((ARRAY['IN_PERSON'::character varying, 'ONLINE'::character varying, 'BOTH'::character varying])::text[]))),
    CONSTRAINT coach_packages_package_type_check CHECK (((package_type)::text = ANY (ARRAY[('SESSION_COUNT'::character varying)::text, ('TIME_BASED'::character varying)::text])))
);


--
-- Name: coach_packages_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.coach_packages_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: coach_packages_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.coach_packages_id_seq OWNED BY public.coach_packages.id;


--
-- Name: coach_portfolio_photos; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.coach_portfolio_photos (
    id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    image_data text,
    caption character varying(300),
    consent_confirmed boolean NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    image_file_id uuid,
    CONSTRAINT chk_coach_portfolio_photos_image CHECK (((image_data IS NOT NULL) OR (image_file_id IS NOT NULL)))
);


--
-- Name: coach_portfolio_photos_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.coach_portfolio_photos_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: coach_portfolio_photos_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.coach_portfolio_photos_id_seq OWNED BY public.coach_portfolio_photos.id;


--
-- Name: coach_profiles; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.coach_profiles (
    id bigint NOT NULL,
    user_id bigint NOT NULL,
    bio character varying(2000),
    is_independent boolean DEFAULT true NOT NULL,
    offers_online boolean DEFAULT false NOT NULL,
    city character varying(100),
    affiliated_gym_id bigint,
    gym_revenue_share_percentage numeric(5,2),
    approval_status character varying(20) DEFAULT 'PENDING'::character varying NOT NULL,
    rejection_reason character varying(500),
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    experience_years integer,
    experience_description character varying(500),
    rejection_seen boolean DEFAULT false NOT NULL,
    affiliated_gym_name character varying(200),
    average_rating numeric(3,2),
    rating_count integer DEFAULT 0 NOT NULL,
    is_verified_top_coach boolean DEFAULT false NOT NULL,
    block_job_offers boolean DEFAULT false NOT NULL,
    min_notice_hours integer,
    credit_balance numeric(10,2) DEFAULT 0 NOT NULL,
    cancellation_strikes integer DEFAULT 0 NOT NULL,
    flagged_for_review boolean DEFAULT false NOT NULL,
    allow_client_workout_logging boolean DEFAULT false NOT NULL,
    photo_image text,
    latitude double precision,
    longitude double precision,
    photo_file_id uuid,
    rejected_at timestamp without time zone,
    national_id_encrypted character varying(255),
    CONSTRAINT chk_coach_profiles_location CHECK ((((latitude IS NULL) AND (longitude IS NULL)) OR ((latitude IS NOT NULL) AND (longitude IS NOT NULL) AND ((latitude >= ('-90'::integer)::double precision) AND (latitude <= (90)::double precision)) AND ((longitude >= ('-180'::integer)::double precision) AND (longitude <= (180)::double precision))))),
    CONSTRAINT coach_profiles_approval_status_check CHECK (((approval_status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('APPROVED'::character varying)::text, ('REJECTED'::character varying)::text]))),
    CONSTRAINT coach_profiles_experience_years_check CHECK ((experience_years >= 0)),
    CONSTRAINT coach_profiles_gym_revenue_share_percentage_check CHECK (((gym_revenue_share_percentage >= (0)::numeric) AND (gym_revenue_share_percentage <= (100)::numeric)))
);


--
-- Name: coach_profiles_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.coach_profiles_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: coach_profiles_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.coach_profiles_id_seq OWNED BY public.coach_profiles.id;


--
-- Name: coach_ratings; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.coach_ratings (
    id bigint NOT NULL,
    booking_id bigint,
    client_profile_id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    stars smallint NOT NULL,
    review_text character varying(1000),
    created_at timestamp without time zone NOT NULL,
    moderation_status character varying(10) DEFAULT 'VISIBLE'::character varying NOT NULL,
    class_registration_id bigint,
    CONSTRAINT ck_coach_ratings_one_source CHECK ((((booking_id IS NOT NULL) AND (class_registration_id IS NULL)) OR ((booking_id IS NULL) AND (class_registration_id IS NOT NULL)))),
    CONSTRAINT coach_ratings_stars_check CHECK (((stars >= 1) AND (stars <= 5)))
);


--
-- Name: coach_ratings_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.coach_ratings_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: coach_ratings_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.coach_ratings_id_seq OWNED BY public.coach_ratings.id;


--
-- Name: coach_session_pricing; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.coach_session_pricing (
    coach_profile_id bigint NOT NULL,
    session_type_id bigint NOT NULL,
    price_egp numeric(10,2) NOT NULL,
    CONSTRAINT coach_session_pricing_price_egp_check CHECK ((price_egp >= (0)::numeric))
);


--
-- Name: coach_specialties; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.coach_specialties (
    coach_profile_id bigint NOT NULL,
    specialty_id bigint NOT NULL
);


--
-- Name: coach_training_history; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.coach_training_history (
    id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    gym_id bigint,
    gym_name character varying(200),
    start_year integer NOT NULL,
    end_year integer NOT NULL
);


--
-- Name: coach_training_history_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.coach_training_history_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: coach_training_history_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.coach_training_history_id_seq OWNED BY public.coach_training_history.id;


--
-- Name: diet_food_items; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.diet_food_items (
    id bigint NOT NULL,
    diet_plan_id bigint NOT NULL,
    meal_type character varying(12) NOT NULL,
    name character varying(150) NOT NULL,
    brand character varying(120),
    portion_amount numeric(8,2),
    portion_unit character varying(10),
    calories integer,
    protein_grams numeric(6,2),
    carbs_grams numeric(6,2),
    fat_grams numeric(6,2),
    notes character varying(500),
    order_index integer DEFAULT 0 NOT NULL,
    CONSTRAINT chk_diet_food_items_meal CHECK (((meal_type)::text = ANY (ARRAY[('BREAKFAST'::character varying)::text, ('LUNCH'::character varying)::text, ('DINNER'::character varying)::text, ('SNACK'::character varying)::text]))),
    CONSTRAINT chk_diet_food_items_unit CHECK (((portion_unit IS NULL) OR ((portion_unit)::text = ANY (ARRAY[('GRAM'::character varying)::text, ('ML'::character varying)::text, ('PIECE'::character varying)::text, ('SERVING'::character varying)::text, ('CUP'::character varying)::text, ('TBSP'::character varying)::text, ('TSP'::character varying)::text, ('OZ'::character varying)::text]))))
);


--
-- Name: diet_food_items_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.diet_food_items_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: diet_food_items_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.diet_food_items_id_seq OWNED BY public.diet_food_items.id;


--
-- Name: diet_plan_requests; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.diet_plan_requests (
    id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    client_package_id bigint NOT NULL,
    plan_date date NOT NULL,
    status character varying(10) DEFAULT 'PENDING'::character varying NOT NULL,
    note character varying(500),
    decline_reason character varying(300),
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    responded_at timestamp without time zone,
    CONSTRAINT chk_diet_plan_requests_status CHECK (((status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('FULFILLED'::character varying)::text, ('DECLINED'::character varying)::text])))
);


--
-- Name: diet_plan_requests_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.diet_plan_requests_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: diet_plan_requests_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.diet_plan_requests_id_seq OWNED BY public.diet_plan_requests.id;


--
-- Name: diet_plans; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.diet_plans (
    id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    coach_profile_id bigint,
    client_package_id bigint,
    plan_date date NOT NULL,
    source character varying(10) NOT NULL,
    title character varying(150) NOT NULL,
    notes character varying(2000),
    completed_at timestamp without time zone,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone,
    CONSTRAINT chk_diet_plans_coach_shape CHECK (((((source)::text = 'COACH'::text) AND (coach_profile_id IS NOT NULL)) OR (((source)::text = 'CLIENT'::text) AND (coach_profile_id IS NULL)))),
    CONSTRAINT chk_diet_plans_source CHECK (((source)::text = ANY (ARRAY[('COACH'::character varying)::text, ('CLIENT'::character varying)::text])))
);


--
-- Name: diet_plans_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.diet_plans_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: diet_plans_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.diet_plans_id_seq OWNED BY public.diet_plans.id;


--
-- Name: diet_template_items; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.diet_template_items (
    id bigint NOT NULL,
    diet_template_id bigint NOT NULL,
    meal_type character varying(12) NOT NULL,
    name character varying(150) NOT NULL,
    brand character varying(120),
    portion_amount numeric(8,2),
    portion_unit character varying(10),
    calories integer,
    protein_grams numeric(6,2),
    carbs_grams numeric(6,2),
    fat_grams numeric(6,2),
    notes character varying(500),
    order_index integer DEFAULT 0 NOT NULL,
    CONSTRAINT chk_diet_template_items_meal CHECK (((meal_type)::text = ANY (ARRAY[('BREAKFAST'::character varying)::text, ('LUNCH'::character varying)::text, ('DINNER'::character varying)::text, ('SNACK'::character varying)::text]))),
    CONSTRAINT chk_diet_template_items_unit CHECK (((portion_unit IS NULL) OR ((portion_unit)::text = ANY (ARRAY[('GRAM'::character varying)::text, ('ML'::character varying)::text, ('PIECE'::character varying)::text, ('SERVING'::character varying)::text, ('CUP'::character varying)::text, ('TBSP'::character varying)::text, ('TSP'::character varying)::text, ('OZ'::character varying)::text]))))
);


--
-- Name: diet_template_items_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.diet_template_items_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: diet_template_items_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.diet_template_items_id_seq OWNED BY public.diet_template_items.id;


--
-- Name: diet_templates; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.diet_templates (
    id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    name character varying(150) NOT NULL,
    notes character varying(2000),
    created_at timestamp without time zone DEFAULT now() NOT NULL
);


--
-- Name: diet_templates_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.diet_templates_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: diet_templates_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.diet_templates_id_seq OWNED BY public.diet_templates.id;


--
-- Name: disputes; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.disputes (
    id bigint NOT NULL,
    booking_id bigint,
    raised_by_user_id bigint NOT NULL,
    reason character varying(1000) NOT NULL,
    status character varying(20) DEFAULT 'OPEN'::character varying NOT NULL,
    resolution_notes character varying(1000),
    refund_issued boolean DEFAULT false NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    resolved_at timestamp without time zone,
    class_registration_id bigint,
    redeemed boolean DEFAULT false NOT NULL,
    client_package_id bigint,
    client_membership_id bigint,
    paid_amount numeric(10,2),
    refund_percentage numeric(5,2),
    refund_amount numeric(10,2),
    CONSTRAINT ck_disputes_one_source CHECK (((((
CASE
    WHEN (booking_id IS NOT NULL) THEN 1
    ELSE 0
END +
CASE
    WHEN (class_registration_id IS NOT NULL) THEN 1
    ELSE 0
END) +
CASE
    WHEN (client_package_id IS NOT NULL) THEN 1
    ELSE 0
END) +
CASE
    WHEN (client_membership_id IS NOT NULL) THEN 1
    ELSE 0
END) = 1)),
    CONSTRAINT ck_disputes_refund_amounts CHECK ((((refund_amount IS NULL) OR (refund_amount >= (0)::numeric)) AND ((paid_amount IS NULL) OR (paid_amount >= (0)::numeric)))),
    CONSTRAINT ck_disputes_refund_percentage CHECK (((refund_percentage IS NULL) OR ((refund_percentage > (0)::numeric) AND (refund_percentage <= (100)::numeric)))),
    CONSTRAINT disputes_status_check CHECK (((status)::text = ANY (ARRAY[('OPEN'::character varying)::text, ('RESOLVED'::character varying)::text, ('REJECTED'::character varying)::text])))
);


--
-- Name: disputes_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.disputes_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: disputes_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.disputes_id_seq OWNED BY public.disputes.id;


--
-- Name: exercises; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.exercises (
    id bigint NOT NULL,
    workout_plan_id bigint NOT NULL,
    name character varying(150) NOT NULL,
    sets integer,
    reps integer,
    rest_seconds integer,
    notes character varying(500),
    order_index integer NOT NULL
);


--
-- Name: exercises_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.exercises_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: exercises_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.exercises_id_seq OWNED BY public.exercises.id;


--
-- Name: files; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.files (
    id uuid NOT NULL,
    purpose character varying(30) NOT NULL,
    visibility character varying(10) NOT NULL,
    content_type character varying(100) NOT NULL,
    size_bytes bigint NOT NULL,
    sha256 character varying(64) NOT NULL,
    owner_user_id bigint,
    uploaded_by_user_id bigint,
    processing_status character varying(20) NOT NULL,
    created_at timestamp without time zone NOT NULL,
    deleted_at timestamp without time zone,
    bytes_removed_at timestamp without time zone,
    CONSTRAINT chk_files_bytes_removed CHECK (((bytes_removed_at IS NULL) OR (deleted_at IS NOT NULL))),
    CONSTRAINT chk_files_content_type CHECK (((content_type)::text = ANY ((ARRAY['application/pdf'::character varying, 'image/png'::character varying, 'image/jpeg'::character varying, 'image/webp'::character varying])::text[]))),
    CONSTRAINT chk_files_purpose CHECK (((purpose)::text = ANY ((ARRAY['COACH_CERTIFICATE'::character varying, 'HEALTH_NOTE_PDF'::character varying, 'PORTFOLIO_PHOTO'::character varying, 'PENALTY_EVIDENCE'::character varying, 'COACH_PHOTO'::character varying, 'GYM_COVER'::character varying, 'GYM_PANORAMA'::character varying, 'HERO_SLIDE'::character varying, 'BANNER'::character varying])::text[]))),
    CONSTRAINT chk_files_size CHECK (((size_bytes > 0) AND (size_bytes <= 5242880))),
    CONSTRAINT chk_files_status CHECK (((processing_status)::text = 'VALIDATED'::text)),
    CONSTRAINT chk_files_visibility CHECK (((((visibility)::text = 'PRIVATE'::text) AND ((purpose)::text = ANY ((ARRAY['COACH_CERTIFICATE'::character varying, 'HEALTH_NOTE_PDF'::character varying, 'PORTFOLIO_PHOTO'::character varying, 'PENALTY_EVIDENCE'::character varying])::text[]))) OR (((visibility)::text = 'PUBLIC'::text) AND ((purpose)::text = ANY ((ARRAY['COACH_PHOTO'::character varying, 'GYM_COVER'::character varying, 'GYM_PANORAMA'::character varying, 'HERO_SLIDE'::character varying, 'BANNER'::character varying])::text[])))))
);


--
-- Name: financial_transactions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.financial_transactions (
    id bigint NOT NULL,
    type character varying(20) NOT NULL,
    status character varying(20) DEFAULT 'COMPLETED'::character varying NOT NULL,
    source_type character varying(12) NOT NULL,
    amount numeric(10,2) NOT NULL,
    coach_amount numeric(10,2),
    gym_amount numeric(10,2),
    currency character varying(3) DEFAULT 'EGP'::character varying NOT NULL,
    reason character varying(40) NOT NULL,
    payment_method character varying(10),
    settlement_status character varying(12),
    payment_id bigint,
    booking_id bigint,
    class_registration_id bigint,
    client_package_id bigint,
    client_membership_id bigint,
    client_profile_id bigint,
    coach_profile_id bigint,
    gym_id bigint,
    initiated_by_user_id bigint,
    reference character varying(40) NOT NULL,
    payment_reference character varying(100),
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    completed_at timestamp without time zone,
    token_purchase_id bigint,
    CONSTRAINT chk_ft_amount CHECK ((amount > (0)::numeric)),
    CONSTRAINT chk_ft_has_source CHECK (((payment_id IS NOT NULL) OR (client_membership_id IS NOT NULL) OR (booking_id IS NOT NULL) OR (class_registration_id IS NOT NULL) OR (client_package_id IS NOT NULL) OR (token_purchase_id IS NOT NULL))),
    CONSTRAINT chk_ft_payout_recipient CHECK (((((type)::text <> 'COACH_PAYOUT'::text) OR (coach_profile_id IS NOT NULL)) AND (((type)::text <> 'GYM_PAYOUT'::text) OR (gym_id IS NOT NULL)))),
    CONSTRAINT chk_ft_source CHECK (((source_type)::text = ANY ((ARRAY['BOOKING'::character varying, 'CLASS'::character varying, 'PACKAGE'::character varying, 'MEMBERSHIP'::character varying, 'TOKENS'::character varying])::text[]))),
    CONSTRAINT chk_ft_status CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'COMPLETED'::character varying, 'FAILED'::character varying, 'REFUNDED'::character varying])::text[]))),
    CONSTRAINT chk_ft_type CHECK (((type)::text = ANY ((ARRAY['CLIENT_PAYMENT'::character varying, 'COACH_PAYOUT'::character varying, 'GYM_PAYOUT'::character varying, 'CLIENT_REFUND'::character varying, 'TOKEN_PURCHASE'::character varying])::text[])))
);


--
-- Name: financial_transactions_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.financial_transactions_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: financial_transactions_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.financial_transactions_id_seq OWNED BY public.financial_transactions.id;


--
-- Name: fitness_connections; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.fitness_connections (
    id bigint NOT NULL,
    user_id bigint NOT NULL,
    provider character varying(20) NOT NULL,
    provider_user_id character varying(128) NOT NULL,
    access_token_encrypted text NOT NULL,
    refresh_token_encrypted text NOT NULL,
    token_expires_at timestamp without time zone NOT NULL,
    scopes character varying(500),
    connected_at timestamp without time zone DEFAULT now() NOT NULL,
    needs_reauth boolean DEFAULT false NOT NULL,
    last_refresh_error_at timestamp without time zone,
    CONSTRAINT chk_fitness_connections_provider CHECK (((provider)::text = 'STRAVA'::text))
);


--
-- Name: fitness_connections_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.fitness_connections_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: fitness_connections_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.fitness_connections_id_seq OWNED BY public.fitness_connections.id;


--
-- Name: grocery_items; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.grocery_items (
    id bigint NOT NULL,
    grocery_list_id bigint NOT NULL,
    category character varying(16) NOT NULL,
    name character varying(150) NOT NULL,
    brand character varying(120),
    quantity numeric(8,2),
    unit character varying(10),
    notes character varying(500),
    purchased boolean DEFAULT false NOT NULL,
    order_index integer DEFAULT 0 NOT NULL,
    CONSTRAINT chk_grocery_items_category CHECK (((category)::text = ANY (ARRAY[('PRODUCE'::character varying)::text, ('DAIRY'::character varying)::text, ('PROTEIN'::character varying)::text, ('BAKERY'::character varying)::text, ('GRAINS'::character varying)::text, ('PANTRY'::character varying)::text, ('FROZEN'::character varying)::text, ('BEVERAGES'::character varying)::text, ('SUPPLEMENTS'::character varying)::text, ('OTHER'::character varying)::text]))),
    CONSTRAINT chk_grocery_items_unit CHECK (((unit IS NULL) OR ((unit)::text = ANY (ARRAY[('GRAM'::character varying)::text, ('ML'::character varying)::text, ('PIECE'::character varying)::text, ('SERVING'::character varying)::text, ('CUP'::character varying)::text, ('TBSP'::character varying)::text, ('TSP'::character varying)::text, ('OZ'::character varying)::text]))))
);


--
-- Name: grocery_items_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.grocery_items_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: grocery_items_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.grocery_items_id_seq OWNED BY public.grocery_items.id;


--
-- Name: grocery_list_requests; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.grocery_list_requests (
    id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    client_package_id bigint NOT NULL,
    list_date date NOT NULL,
    status character varying(10) DEFAULT 'PENDING'::character varying NOT NULL,
    note character varying(500),
    decline_reason character varying(300),
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    responded_at timestamp without time zone,
    CONSTRAINT chk_grocery_list_requests_status CHECK (((status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('FULFILLED'::character varying)::text, ('DECLINED'::character varying)::text])))
);


--
-- Name: grocery_list_requests_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.grocery_list_requests_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: grocery_list_requests_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.grocery_list_requests_id_seq OWNED BY public.grocery_list_requests.id;


--
-- Name: grocery_lists; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.grocery_lists (
    id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    coach_profile_id bigint,
    client_package_id bigint,
    list_date date NOT NULL,
    source character varying(10) NOT NULL,
    title character varying(150) NOT NULL,
    notes character varying(2000),
    completed_at timestamp without time zone,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone,
    CONSTRAINT chk_grocery_lists_coach_shape CHECK (((((source)::text = 'COACH'::text) AND (coach_profile_id IS NOT NULL)) OR (((source)::text = 'CLIENT'::text) AND (coach_profile_id IS NULL)))),
    CONSTRAINT chk_grocery_lists_source CHECK (((source)::text = ANY (ARRAY[('COACH'::character varying)::text, ('CLIENT'::character varying)::text])))
);


--
-- Name: grocery_lists_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.grocery_lists_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: grocery_lists_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.grocery_lists_id_seq OWNED BY public.grocery_lists.id;


--
-- Name: grocery_template_items; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.grocery_template_items (
    id bigint NOT NULL,
    grocery_template_id bigint NOT NULL,
    category character varying(16) NOT NULL,
    name character varying(150) NOT NULL,
    brand character varying(120),
    quantity numeric(8,2),
    unit character varying(10),
    notes character varying(500),
    order_index integer DEFAULT 0 NOT NULL,
    CONSTRAINT chk_grocery_template_items_category CHECK (((category)::text = ANY (ARRAY[('PRODUCE'::character varying)::text, ('DAIRY'::character varying)::text, ('PROTEIN'::character varying)::text, ('BAKERY'::character varying)::text, ('GRAINS'::character varying)::text, ('PANTRY'::character varying)::text, ('FROZEN'::character varying)::text, ('BEVERAGES'::character varying)::text, ('SUPPLEMENTS'::character varying)::text, ('OTHER'::character varying)::text]))),
    CONSTRAINT chk_grocery_template_items_unit CHECK (((unit IS NULL) OR ((unit)::text = ANY (ARRAY[('GRAM'::character varying)::text, ('ML'::character varying)::text, ('PIECE'::character varying)::text, ('SERVING'::character varying)::text, ('CUP'::character varying)::text, ('TBSP'::character varying)::text, ('TSP'::character varying)::text, ('OZ'::character varying)::text]))))
);


--
-- Name: grocery_template_items_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.grocery_template_items_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: grocery_template_items_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.grocery_template_items_id_seq OWNED BY public.grocery_template_items.id;


--
-- Name: grocery_templates; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.grocery_templates (
    id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    name character varying(150) NOT NULL,
    notes character varying(2000),
    created_at timestamp without time zone DEFAULT now() NOT NULL
);


--
-- Name: grocery_templates_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.grocery_templates_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: grocery_templates_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.grocery_templates_id_seq OWNED BY public.grocery_templates.id;


--
-- Name: gym_area_links; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.gym_area_links (
    id bigint NOT NULL,
    from_area_id bigint NOT NULL,
    to_area_id bigint NOT NULL,
    direction character varying(20),
    created_at timestamp without time zone DEFAULT now(),
    yaw double precision NOT NULL,
    pitch double precision NOT NULL,
    label character varying(60),
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    CONSTRAINT chk_gym_area_links_position CHECK (((yaw >= (0)::double precision) AND (yaw < (6.2832)::double precision) AND ((pitch >= ('-1.5708'::numeric)::double precision) AND (pitch <= (1.5708)::double precision)))),
    CONSTRAINT gym_area_links_direction_check CHECK (((direction)::text = ANY (ARRAY[('FORWARD'::character varying)::text, ('RIGHT'::character varying)::text, ('BACK'::character varying)::text, ('LEFT'::character varying)::text]))),
    CONSTRAINT gym_area_links_no_self_link CHECK ((from_area_id <> to_area_id))
);


--
-- Name: gym_area_links_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.gym_area_links_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: gym_area_links_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.gym_area_links_id_seq OWNED BY public.gym_area_links.id;


--
-- Name: gym_areas; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.gym_areas (
    id bigint NOT NULL,
    gym_id bigint NOT NULL,
    area_name character varying(200) NOT NULL,
    panorama_image text,
    order_index integer DEFAULT 0 NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    panorama_file_id uuid,
    initial_yaw double precision DEFAULT 0 NOT NULL,
    initial_pitch double precision DEFAULT 0 NOT NULL,
    thumbnail_file_id uuid,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    CONSTRAINT chk_gym_areas_panorama CHECK (((panorama_image IS NOT NULL) OR (panorama_file_id IS NOT NULL))),
    CONSTRAINT chk_gym_areas_view CHECK (((initial_yaw >= (0)::double precision) AND (initial_yaw < (6.2832)::double precision) AND ((initial_pitch >= ('-1.5708'::numeric)::double precision) AND (initial_pitch <= (1.5708)::double precision))))
);


--
-- Name: gym_areas_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.gym_areas_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: gym_areas_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.gym_areas_id_seq OWNED BY public.gym_areas.id;


--
-- Name: gym_invitations; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.gym_invitations (
    id bigint NOT NULL,
    gym_id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    position_id bigint,
    message character varying(500),
    contact_email character varying(255),
    contact_phone character varying(20),
    status character varying(10) DEFAULT 'PENDING'::character varying NOT NULL,
    sent_at timestamp without time zone DEFAULT now() NOT NULL,
    responded_at timestamp without time zone,
    withdrawn_by_suspension boolean DEFAULT false NOT NULL,
    CONSTRAINT gym_invitations_status_check CHECK (((status)::text = ANY (ARRAY['PENDING'::text, 'ACCEPTED'::text, 'DECLINED'::text, 'WITHDRAWN'::text])))
);


--
-- Name: gym_invitations_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.gym_invitations_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: gym_invitations_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.gym_invitations_id_seq OWNED BY public.gym_invitations.id;


--
-- Name: gym_positions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.gym_positions (
    id bigint NOT NULL,
    gym_id bigint NOT NULL,
    title character varying(150) NOT NULL,
    specialty_id bigint,
    description character varying(1000),
    status character varying(20) DEFAULT 'OPEN'::character varying NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    required_count integer DEFAULT 1 NOT NULL,
    closed_by_suspension boolean DEFAULT false NOT NULL,
    CONSTRAINT gym_positions_required_count_check CHECK ((required_count >= 1)),
    CONSTRAINT gym_positions_status_check CHECK (((status)::text = ANY (ARRAY[('OPEN'::character varying)::text, ('CLOSED'::character varying)::text])))
);


--
-- Name: gym_positions_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.gym_positions_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: gym_positions_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.gym_positions_id_seq OWNED BY public.gym_positions.id;


--
-- Name: gym_ratings; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.gym_ratings (
    id bigint NOT NULL,
    class_registration_id bigint,
    client_profile_id bigint NOT NULL,
    gym_id bigint NOT NULL,
    stars smallint NOT NULL,
    review_text character varying(1000),
    created_at timestamp without time zone NOT NULL,
    moderation_status character varying(10) DEFAULT 'VISIBLE'::character varying NOT NULL,
    client_membership_id bigint,
    CONSTRAINT ck_gym_ratings_one_source CHECK (((class_registration_id IS NOT NULL) <> (client_membership_id IS NOT NULL))),
    CONSTRAINT gym_ratings_stars_check CHECK (((stars >= 1) AND (stars <= 5)))
);


--
-- Name: gym_ratings_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.gym_ratings_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: gym_ratings_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.gym_ratings_id_seq OWNED BY public.gym_ratings.id;


--
-- Name: gym_session_pricing; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.gym_session_pricing (
    gym_id bigint NOT NULL,
    session_type_id bigint NOT NULL,
    price_egp numeric(10,2) NOT NULL,
    CONSTRAINT gym_session_pricing_price_egp_check CHECK ((price_egp >= (0)::numeric))
);


--
-- Name: gym_tours; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.gym_tours (
    id bigint NOT NULL,
    gym_id bigint NOT NULL,
    status character varying(10) DEFAULT 'DRAFT'::character varying NOT NULL,
    start_area_id bigint,
    published_at timestamp without time zone,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    CONSTRAINT chk_gym_tours_published_start CHECK ((((status)::text <> 'PUBLISHED'::text) OR (start_area_id IS NOT NULL))),
    CONSTRAINT chk_gym_tours_status CHECK (((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'PUBLISHED'::character varying])::text[])))
);


--
-- Name: gym_tours_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.gym_tours_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: gym_tours_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.gym_tours_id_seq OWNED BY public.gym_tours.id;


--
-- Name: gyms; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.gyms (
    id bigint NOT NULL,
    manager_user_id bigint NOT NULL,
    business_name character varying(200) NOT NULL,
    registration_number character varying(100) NOT NULL,
    address character varying(255) NOT NULL,
    city character varying(100) NOT NULL,
    latitude double precision,
    longitude double precision,
    approval_status character varying(20) DEFAULT 'PENDING'::character varying NOT NULL,
    rejection_reason character varying(500),
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    building_number character varying(50),
    street_name character varying(200),
    area character varying(200),
    governorate character varying(100),
    google_maps_url character varying(500),
    rejection_seen boolean DEFAULT false NOT NULL,
    average_rating numeric(3,2),
    rating_count integer DEFAULT 0 NOT NULL,
    bio character varying(2000),
    auto_assign_coaches boolean DEFAULT true NOT NULL,
    credit_balance numeric(10,2) DEFAULT 0 NOT NULL,
    cover_image text,
    cover_file_id uuid,
    CONSTRAINT chk_gyms_location CHECK ((((latitude IS NULL) AND (longitude IS NULL)) OR ((latitude IS NOT NULL) AND (longitude IS NOT NULL) AND ((latitude >= ('-90'::integer)::double precision) AND (latitude <= (90)::double precision)) AND ((longitude >= ('-180'::integer)::double precision) AND (longitude <= (180)::double precision))))),
    CONSTRAINT gyms_approval_status_check CHECK (((approval_status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('APPROVED'::character varying)::text, ('REJECTED'::character varying)::text])))
);


--
-- Name: gyms_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.gyms_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: gyms_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.gyms_id_seq OWNED BY public.gyms.id;


--
-- Name: health_metric_annotations; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.health_metric_annotations (
    id bigint NOT NULL,
    health_metric_id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    text character varying(1000) NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL
);


--
-- Name: health_metric_annotations_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.health_metric_annotations_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: health_metric_annotations_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.health_metric_annotations_id_seq OWNED BY public.health_metric_annotations.id;


--
-- Name: health_metrics; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.health_metrics (
    id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    weight_kg double precision NOT NULL,
    bmr integer CONSTRAINT health_metrics_bmi_not_null NOT NULL,
    recorded_at timestamp without time zone DEFAULT now() NOT NULL,
    height_cm double precision NOT NULL,
    fitness_goal character varying(200),
    activity_level character varying(30),
    medical_info character varying(1000),
    CONSTRAINT health_metrics_activity_level_check CHECK (((activity_level)::text = ANY (ARRAY[('SEDENTARY'::character varying)::text, ('LIGHTLY_ACTIVE'::character varying)::text, ('MODERATELY_ACTIVE'::character varying)::text, ('VERY_ACTIVE'::character varying)::text, ('EXTRA_ACTIVE'::character varying)::text])))
);


--
-- Name: health_metrics_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.health_metrics_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: health_metrics_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.health_metrics_id_seq OWNED BY public.health_metrics.id;


--
-- Name: health_notes; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.health_notes (
    id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    note_type character varying(20) NOT NULL,
    description character varying(1000) NOT NULL,
    recorded_at timestamp without time zone DEFAULT now() NOT NULL,
    pdf_attachment text,
    pdf_status character varying(10) DEFAULT 'PENDING'::character varying NOT NULL,
    pdf_rejection character varying(300),
    pdf_file_id uuid,
    CONSTRAINT health_notes_note_type_check CHECK (((note_type)::text = ANY (ARRAY[('INJURY'::character varying)::text, ('MEDICAL'::character varying)::text]))),
    CONSTRAINT health_notes_pdf_status_check CHECK (((pdf_status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('APPROVED'::character varying)::text, ('REJECTED'::character varying)::text])))
);


--
-- Name: health_notes_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.health_notes_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: health_notes_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.health_notes_id_seq OWNED BY public.health_notes.id;


--
-- Name: hero_slides; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.hero_slides (
    slot character varying(20) NOT NULL,
    image text,
    image_file_id uuid
);


--
-- Name: idempotency_keys; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.idempotency_keys (
    id bigint NOT NULL,
    idempotency_key character varying(200) NOT NULL,
    user_id bigint NOT NULL,
    endpoint character varying(200) NOT NULL,
    request_fingerprint character(64) NOT NULL,
    state character varying(20) DEFAULT 'IN_PROGRESS'::character varying NOT NULL,
    response_status integer,
    response_body text,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    completed_at timestamp without time zone,
    CONSTRAINT ck_idempotency_state CHECK (((state)::text = ANY ((ARRAY['IN_PROGRESS'::character varying, 'COMPLETED'::character varying])::text[])))
);


--
-- Name: idempotency_keys_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.idempotency_keys_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: idempotency_keys_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.idempotency_keys_id_seq OWNED BY public.idempotency_keys.id;


--
-- Name: leaderboard_state; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.leaderboard_state (
    id smallint NOT NULL,
    activated_at timestamp without time zone NOT NULL,
    CONSTRAINT chk_leaderboard_state_singleton CHECK ((id = 1))
);


--
-- Name: logged_exercises; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.logged_exercises (
    id bigint NOT NULL,
    workout_log_id bigint NOT NULL,
    name character varying(150) NOT NULL,
    sets integer,
    reps integer,
    weight numeric(6,2),
    notes character varying(500),
    order_index integer NOT NULL
);


--
-- Name: logged_exercises_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.logged_exercises_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: logged_exercises_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.logged_exercises_id_seq OWNED BY public.logged_exercises.id;


--
-- Name: loyalty_perk_redemptions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.loyalty_perk_redemptions (
    id bigint NOT NULL,
    loyalty_perk_id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    points_spent integer NOT NULL,
    redeemed_at timestamp without time zone DEFAULT now() NOT NULL
);


--
-- Name: loyalty_perk_redemptions_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.loyalty_perk_redemptions_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: loyalty_perk_redemptions_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.loyalty_perk_redemptions_id_seq OWNED BY public.loyalty_perk_redemptions.id;


--
-- Name: loyalty_perks; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.loyalty_perks (
    id bigint NOT NULL,
    name character varying(150) NOT NULL,
    description character varying(500),
    point_cost integer NOT NULL,
    redemption_limit integer,
    scope character varying(15) NOT NULL,
    coach_profile_id bigint,
    gym_id bigint,
    is_active boolean DEFAULT true NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    CONSTRAINT loyalty_perks_check CHECK (((((scope)::text = 'PLATFORM'::text) AND (coach_profile_id IS NULL) AND (gym_id IS NULL)) OR (((scope)::text = 'COACH'::text) AND (coach_profile_id IS NOT NULL) AND (gym_id IS NULL)) OR (((scope)::text = 'GYM'::text) AND (gym_id IS NOT NULL) AND (coach_profile_id IS NULL)))),
    CONSTRAINT loyalty_perks_scope_check CHECK (((scope)::text = ANY (ARRAY[('PLATFORM'::character varying)::text, ('COACH'::character varying)::text, ('GYM'::character varying)::text])))
);


--
-- Name: loyalty_perks_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.loyalty_perks_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: loyalty_perks_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.loyalty_perks_id_seq OWNED BY public.loyalty_perks.id;


--
-- Name: membership_tiers; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.membership_tiers (
    id bigint NOT NULL,
    gym_id bigint NOT NULL,
    name character varying(150) NOT NULL,
    price numeric(10,2) NOT NULL,
    duration_days integer NOT NULL,
    description character varying(1000),
    is_active boolean DEFAULT true NOT NULL,
    created_at timestamp without time zone NOT NULL,
    coach_profile_id bigint,
    includes_classes boolean DEFAULT false NOT NULL
);


--
-- Name: membership_tiers_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.membership_tiers_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: membership_tiers_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.membership_tiers_id_seq OWNED BY public.membership_tiers.id;


--
-- Name: notifications; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.notifications (
    id bigint NOT NULL,
    user_id bigint NOT NULL,
    title character varying(150) NOT NULL,
    body character varying(1000) NOT NULL,
    is_read boolean DEFAULT false NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    message_key character varying(100),
    params_json text,
    ref_type character varying(30),
    ref_id bigint
);


--
-- Name: notifications_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.notifications_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: notifications_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.notifications_id_seq OWNED BY public.notifications.id;


--
-- Name: oauth_accounts; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.oauth_accounts (
    id bigint NOT NULL,
    user_id bigint NOT NULL,
    provider character varying(20) NOT NULL,
    provider_user_id character varying(128) NOT NULL,
    email character varying(255),
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    CONSTRAINT chk_oauth_accounts_provider CHECK (((provider)::text = 'GOOGLE'::text))
);


--
-- Name: oauth_accounts_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.oauth_accounts_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: oauth_accounts_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.oauth_accounts_id_seq OWNED BY public.oauth_accounts.id;


--
-- Name: oauth_states; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.oauth_states (
    id bigint NOT NULL,
    state_hash character varying(64) NOT NULL,
    user_id bigint NOT NULL,
    provider character varying(20) NOT NULL,
    expires_at timestamp without time zone NOT NULL,
    used_at timestamp without time zone,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    CONSTRAINT chk_oauth_states_provider CHECK (((provider)::text = 'STRAVA'::text))
);


--
-- Name: oauth_states_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.oauth_states_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: oauth_states_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.oauth_states_id_seq OWNED BY public.oauth_states.id;


--
-- Name: package_cancellation_decisions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.package_cancellation_decisions (
    id bigint NOT NULL,
    booking_id bigint NOT NULL,
    client_package_id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    decision character varying(10),
    decided_at timestamp without time zone,
    created_at timestamp without time zone NOT NULL,
    CONSTRAINT package_cancellation_decisions_decision_check CHECK (((decision)::text = ANY (ARRAY[('RETURN'::character varying)::text, ('CONSUME'::character varying)::text])))
);


--
-- Name: package_cancellation_decisions_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.package_cancellation_decisions_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: package_cancellation_decisions_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.package_cancellation_decisions_id_seq OWNED BY public.package_cancellation_decisions.id;


--
-- Name: package_conversations; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.package_conversations (
    id bigint NOT NULL,
    client_package_id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    last_message_id bigint,
    last_message_at timestamp without time zone,
    client_last_read_message_id bigint,
    coach_last_read_message_id bigint
);


--
-- Name: package_conversations_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.package_conversations_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: package_conversations_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.package_conversations_id_seq OWNED BY public.package_conversations.id;


--
-- Name: package_messages; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.package_messages (
    id bigint NOT NULL,
    conversation_id bigint NOT NULL,
    sender_user_id bigint NOT NULL,
    sender_role character varying(10) NOT NULL,
    message_type character varying(10) DEFAULT 'TEXT'::character varying NOT NULL,
    content character varying(2000) NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    CONSTRAINT ck_pkg_msg_content CHECK ((length(btrim((content)::text)) > 0)),
    CONSTRAINT ck_pkg_msg_sender_role CHECK (((sender_role)::text = ANY ((ARRAY['CLIENT'::character varying, 'COACH'::character varying])::text[]))),
    CONSTRAINT ck_pkg_msg_type CHECK (((message_type)::text = 'TEXT'::text))
);


--
-- Name: package_messages_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.package_messages_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: package_messages_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.package_messages_id_seq OWNED BY public.package_messages.id;


--
-- Name: package_ratings; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.package_ratings (
    id bigint NOT NULL,
    client_package_id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    stars smallint NOT NULL,
    review_text character varying(1000),
    created_at timestamp without time zone NOT NULL,
    moderation_status character varying(10) DEFAULT 'VISIBLE'::character varying NOT NULL,
    CONSTRAINT package_ratings_stars_check CHECK (((stars >= 1) AND (stars <= 5)))
);


--
-- Name: package_ratings_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.package_ratings_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: package_ratings_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.package_ratings_id_seq OWNED BY public.package_ratings.id;


--
-- Name: package_visits; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.package_visits (
    id bigint NOT NULL,
    client_package_id bigint NOT NULL,
    coach_profile_id bigint,
    qr_credential_id bigint,
    scanned_by_user_id bigint,
    status character varying(12) NOT NULL,
    attended_at timestamp without time zone NOT NULL,
    completed_at timestamp without time zone,
    completed_by_user_id bigint,
    cancelled_at timestamp without time zone,
    session_used boolean DEFAULT false NOT NULL,
    points_awarded integer DEFAULT 0 NOT NULL,
    CONSTRAINT chk_package_visits_status CHECK (((status)::text = ANY ((ARRAY['ATTENDED'::character varying, 'COMPLETED'::character varying, 'CANCELLED'::character varying])::text[])))
);


--
-- Name: package_visits_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.package_visits_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: package_visits_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.package_visits_id_seq OWNED BY public.package_visits.id;


--
-- Name: password_reset_tokens; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.password_reset_tokens (
    id bigint NOT NULL,
    user_id bigint NOT NULL,
    token character varying(64) NOT NULL,
    expires_at timestamp without time zone NOT NULL,
    used boolean DEFAULT false NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL
);


--
-- Name: password_reset_tokens_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.password_reset_tokens_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: password_reset_tokens_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.password_reset_tokens_id_seq OWNED BY public.password_reset_tokens.id;


--
-- Name: payments; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.payments (
    id bigint NOT NULL,
    booking_id bigint,
    client_profile_id bigint,
    amount numeric(10,2) NOT NULL,
    gym_payout_amount numeric(10,2),
    paymob_transaction_id character varying(100),
    status character varying(20) DEFAULT 'PENDING'::character varying NOT NULL,
    paid_at timestamp without time zone,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    coach_payout_amount numeric(10,2) NOT NULL,
    payer_type character varying(10) DEFAULT 'CLIENT'::character varying NOT NULL,
    purpose character varying(20) DEFAULT 'BOOKING'::character varying NOT NULL,
    coach_profile_id bigint,
    gym_id bigint,
    client_package_id bigint,
    class_registration_id bigint,
    settlement_status character varying(12) DEFAULT 'RELEASED'::character varying NOT NULL,
    released_at timestamp without time zone,
    coach_released_at timestamp without time zone,
    gym_released_at timestamp without time zone,
    coach_payout_held_at timestamp without time zone,
    coach_payout_held_by bigint,
    coach_payout_hold_reason character varying(500),
    gym_payout_held_at timestamp without time zone,
    gym_payout_held_by bigint,
    gym_payout_hold_reason character varying(500),
    CONSTRAINT chk_payments_coach_payout_amount CHECK ((coach_payout_amount >= (0)::numeric)),
    CONSTRAINT chk_payments_payer_type CHECK (((payer_type)::text = ANY (ARRAY[('CLIENT'::character varying)::text, ('COACH'::character varying)::text, ('GYM'::character varying)::text]))),
    CONSTRAINT chk_payments_purpose CHECK (((purpose)::text = ANY (ARRAY[('BOOKING'::character varying)::text, ('PENALTY'::character varying)::text, ('PACKAGE'::character varying)::text, ('CLASS'::character varying)::text]))),
    CONSTRAINT chk_payments_shape CHECK (((((purpose)::text = 'BOOKING'::text) AND (booking_id IS NOT NULL) AND (client_profile_id IS NOT NULL)) OR (((purpose)::text = 'PACKAGE'::text) AND (client_package_id IS NOT NULL) AND (client_profile_id IS NOT NULL)) OR (((purpose)::text = 'CLASS'::text) AND (class_registration_id IS NOT NULL) AND (client_profile_id IS NOT NULL)) OR (((purpose)::text = 'PENALTY'::text) AND ((((payer_type)::text = 'CLIENT'::text) AND (client_profile_id IS NOT NULL)) OR (((payer_type)::text = 'COACH'::text) AND (coach_profile_id IS NOT NULL)) OR (((payer_type)::text = 'GYM'::text) AND (gym_id IS NOT NULL)))))),
    CONSTRAINT ck_payments_settlement_status CHECK (((settlement_status)::text = ANY (ARRAY[('HELD'::character varying)::text, ('RELEASED'::character varying)::text]))),
    CONSTRAINT payments_amount_check CHECK ((amount >= (0)::numeric)),
    CONSTRAINT payments_gym_payout_amount_check CHECK ((gym_payout_amount >= (0)::numeric)),
    CONSTRAINT payments_status_check CHECK (((status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('COMPLETED'::character varying)::text, ('FAILED'::character varying)::text, ('REFUNDED'::character varying)::text])))
);


--
-- Name: payments_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.payments_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: payments_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.payments_id_seq OWNED BY public.payments.id;


--
-- Name: payout_events; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.payout_events (
    id bigint NOT NULL,
    action character varying(20) NOT NULL,
    override_payout boolean DEFAULT false NOT NULL,
    source_type character varying(12) NOT NULL,
    source_id bigint,
    payment_id bigint,
    client_membership_id bigint,
    recipient_type character varying(10) NOT NULL,
    client_profile_id bigint,
    coach_profile_id bigint,
    gym_id bigint,
    amount numeric(10,2) NOT NULL,
    previous_state character varying(20),
    new_state character varying(20),
    source_status character varying(20),
    reason character varying(500),
    admin_user_id bigint,
    payment_reference character varying(100),
    payout_reference character varying(40),
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    failure_reason character varying(500),
    CONSTRAINT chk_pe_action CHECK (((action)::text = ANY ((ARRAY['HOLD'::character varying, 'RELEASE_HOLD'::character varying, 'SEND_TO_COACH'::character varying, 'SEND_TO_GYM'::character varying, 'SEND_TO_CLIENT'::character varying])::text[]))),
    CONSTRAINT chk_pe_amount CHECK ((amount >= (0)::numeric)),
    CONSTRAINT chk_pe_has_source CHECK (((payment_id IS NOT NULL) OR (client_membership_id IS NOT NULL))),
    CONSTRAINT chk_pe_recipient CHECK (((recipient_type)::text = ANY ((ARRAY['CLIENT'::character varying, 'COACH'::character varying, 'GYM'::character varying])::text[]))),
    CONSTRAINT chk_pe_source CHECK (((source_type)::text = ANY ((ARRAY['BOOKING'::character varying, 'CLASS'::character varying, 'PACKAGE'::character varying, 'MEMBERSHIP'::character varying])::text[])))
);


--
-- Name: payout_events_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.payout_events_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: payout_events_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.payout_events_id_seq OWNED BY public.payout_events.id;


--
-- Name: penalty_appeals; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.penalty_appeals (
    id bigint NOT NULL,
    penalty_charge_id bigint NOT NULL,
    submitted_by_user_id bigint NOT NULL,
    reason character varying(1000) NOT NULL,
    evidence text,
    status character varying(10) DEFAULT 'PENDING'::character varying NOT NULL,
    admin_notes character varying(500),
    reversed_amount numeric(10,2),
    submitted_at timestamp without time zone DEFAULT now() NOT NULL,
    responded_at timestamp without time zone,
    evidence_file_id uuid,
    CONSTRAINT penalty_appeals_status_check CHECK (((status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('APPROVED'::character varying)::text, ('REJECTED'::character varying)::text])))
);


--
-- Name: penalty_appeals_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.penalty_appeals_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: penalty_appeals_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.penalty_appeals_id_seq OWNED BY public.penalty_appeals.id;


--
-- Name: penalty_charges; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.penalty_charges (
    id bigint NOT NULL,
    client_profile_id bigint,
    booking_id bigint,
    class_registration_id bigint,
    coach_profile_id bigint,
    gym_id bigint,
    amount numeric(10,2) NOT NULL,
    paid boolean DEFAULT false NOT NULL,
    created_at timestamp without time zone NOT NULL,
    paid_at timestamp without time zone,
    payer_type character varying(10) DEFAULT 'CLIENT'::character varying NOT NULL,
    class_schedule_id bigint,
    reversed_amount numeric(10,2) DEFAULT 0 NOT NULL,
    CONSTRAINT chk_penalty_charges_one_source CHECK ((((booking_id IS NOT NULL) AND (class_registration_id IS NULL) AND (class_schedule_id IS NULL)) OR ((booking_id IS NULL) AND (class_registration_id IS NOT NULL) AND (class_schedule_id IS NULL)) OR ((booking_id IS NULL) AND (class_registration_id IS NULL) AND (class_schedule_id IS NOT NULL))))
);


--
-- Name: penalty_charges_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.penalty_charges_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: penalty_charges_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.penalty_charges_id_seq OWNED BY public.penalty_charges.id;


--
-- Name: platform_account; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.platform_account (
    id smallint DEFAULT 1 NOT NULL,
    credit_balance numeric(12,2) DEFAULT 0 NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    CONSTRAINT platform_account_id_check CHECK ((id = 1))
);


--
-- Name: promo_code_clients; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.promo_code_clients (
    promo_code_id bigint NOT NULL,
    client_profile_id bigint NOT NULL
);


--
-- Name: promo_code_redemptions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.promo_code_redemptions (
    id bigint NOT NULL,
    promo_code_id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    context_type character varying(20) NOT NULL,
    context_id bigint NOT NULL,
    discount_amount numeric(10,2) NOT NULL,
    redeemed_at timestamp without time zone NOT NULL,
    cancelled_at timestamp without time zone,
    use_returned boolean DEFAULT false NOT NULL,
    CONSTRAINT ck_promo_redemptions_returned_when_cancelled CHECK (((NOT use_returned) OR (cancelled_at IS NOT NULL))),
    CONSTRAINT promo_code_redemptions_context_type_check CHECK (((context_type)::text = ANY (ARRAY[('BOOKING'::character varying)::text, ('CLASS'::character varying)::text, ('MEMBERSHIP'::character varying)::text, ('PACKAGE'::character varying)::text])))
);


--
-- Name: promo_code_redemptions_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.promo_code_redemptions_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: promo_code_redemptions_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.promo_code_redemptions_id_seq OWNED BY public.promo_code_redemptions.id;


--
-- Name: promo_codes; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.promo_codes (
    id bigint NOT NULL,
    code character varying(50) NOT NULL,
    discount_type character varying(15) NOT NULL,
    discount_value numeric(10,2) NOT NULL,
    scope character varying(15) NOT NULL,
    coach_profile_id bigint,
    gym_id bigint,
    expires_at timestamp without time zone,
    is_active boolean DEFAULT true NOT NULL,
    created_at timestamp without time zone NOT NULL,
    owner_client_profile_id bigint,
    single_use boolean DEFAULT false NOT NULL,
    max_redemptions integer,
    max_per_client integer DEFAULT 1,
    CONSTRAINT chk_promo_codes_scope_fields CHECK (((((scope)::text = ANY (ARRAY['PLATFORM'::text, 'CLIENT_LIST'::text])) AND (coach_profile_id IS NULL) AND (gym_id IS NULL) AND (owner_client_profile_id IS NULL)) OR (((scope)::text = 'COACH'::text) AND (coach_profile_id IS NOT NULL) AND (gym_id IS NULL) AND (owner_client_profile_id IS NULL)) OR (((scope)::text = 'GYM'::text) AND (gym_id IS NOT NULL) AND (coach_profile_id IS NULL) AND (owner_client_profile_id IS NULL)) OR (((scope)::text = 'CLIENT'::text) AND (owner_client_profile_id IS NOT NULL) AND (coach_profile_id IS NULL) AND (gym_id IS NULL)))),
    CONSTRAINT ck_promo_codes_max_per_client CHECK (((max_per_client IS NULL) OR (max_per_client > 0))),
    CONSTRAINT ck_promo_codes_max_redemptions CHECK (((max_redemptions IS NULL) OR (max_redemptions > 0))),
    CONSTRAINT promo_codes_discount_type_check CHECK (((discount_type)::text = ANY (ARRAY[('PERCENTAGE'::character varying)::text, ('FIXED_AMOUNT'::character varying)::text]))),
    CONSTRAINT promo_codes_scope_check CHECK (((scope)::text = ANY (ARRAY['PLATFORM'::text, 'COACH'::text, 'GYM'::text, 'CLIENT'::text, 'CLIENT_LIST'::text])))
);


--
-- Name: promo_codes_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.promo_codes_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: promo_codes_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.promo_codes_id_seq OWNED BY public.promo_codes.id;


--
-- Name: provider_events; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.provider_events (
    id bigint NOT NULL,
    provider character varying(40) NOT NULL,
    event_id character varying(200) NOT NULL,
    provider_reference character varying(200),
    payload_sha256 character(64) NOT NULL,
    outcome character varying(32) NOT NULL,
    detail character varying(500),
    received_at timestamp without time zone DEFAULT now() NOT NULL,
    CONSTRAINT ck_provider_events_outcome CHECK (((outcome)::text = ANY ((ARRAY['PROCESSED'::character varying, 'IGNORED_NOT_PAID'::character varying, 'REJECTED_NO_MATCH'::character varying, 'REJECTED_AMOUNT'::character varying])::text[])))
);


--
-- Name: provider_events_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.provider_events_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: provider_events_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.provider_events_id_seq OWNED BY public.provider_events.id;


--
-- Name: qr_credentials; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.qr_credentials (
    id bigint NOT NULL,
    public_id uuid NOT NULL,
    token_hash character varying(64) NOT NULL,
    token_encrypted text NOT NULL,
    purpose character varying(24) NOT NULL,
    settlement_mode character varying(16) NOT NULL,
    booking_id bigint,
    class_registration_id bigint,
    client_package_id bigint,
    client_membership_id bigint,
    subject_user_id bigint NOT NULL,
    authorized_scanner_user_id bigint,
    single_use boolean DEFAULT true NOT NULL,
    expires_at timestamp without time zone NOT NULL,
    status character varying(12) DEFAULT 'ACTIVE'::character varying NOT NULL,
    used_at timestamp without time zone,
    used_by_user_id bigint,
    use_count integer DEFAULT 0 NOT NULL,
    revoked_at timestamp without time zone,
    revoked_reason character varying(200),
    rotated_from_id bigint,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    version integer DEFAULT 0 NOT NULL,
    auth_session_id bigint,
    CONSTRAINT ck_qr_mode CHECK (((settlement_mode)::text = ANY (ARRAY[('RELEASE_HELD'::character varying)::text, ('CONFIRM_CASH'::character varying)::text]))),
    CONSTRAINT ck_qr_one_subject CHECK (((((
CASE
    WHEN (booking_id IS NOT NULL) THEN 1
    ELSE 0
END +
CASE
    WHEN (class_registration_id IS NOT NULL) THEN 1
    ELSE 0
END) +
CASE
    WHEN (client_package_id IS NOT NULL) THEN 1
    ELSE 0
END) +
CASE
    WHEN (client_membership_id IS NOT NULL) THEN 1
    ELSE 0
END) = 1)),
    CONSTRAINT ck_qr_purpose CHECK (((purpose)::text = ANY (ARRAY[('SESSION'::character varying)::text, ('CLASS'::character varying)::text, ('PACKAGE'::character varying)::text, ('MEMBERSHIP'::character varying)::text]))),
    CONSTRAINT ck_qr_status CHECK (((status)::text = ANY (ARRAY[('ACTIVE'::character varying)::text, ('USED'::character varying)::text, ('REVOKED'::character varying)::text])))
);


--
-- Name: qr_credentials_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.qr_credentials_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: qr_credentials_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.qr_credentials_id_seq OWNED BY public.qr_credentials.id;


--
-- Name: qr_scan_events; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.qr_scan_events (
    id bigint NOT NULL,
    qr_credential_id bigint,
    public_id uuid,
    outcome character varying(24) NOT NULL,
    scanner_user_id bigint,
    client_ip character varying(64),
    user_agent character varying(300),
    detail character varying(300),
    suspicious boolean DEFAULT false NOT NULL,
    suspicion_reason character varying(200),
    scanned_at timestamp without time zone DEFAULT now() NOT NULL,
    CONSTRAINT ck_qr_scan_outcome CHECK (((outcome)::text = ANY ((ARRAY['VALID'::character varying, 'EXPIRED'::character varying, 'ALREADY_USED'::character varying, 'REVOKED'::character varying, 'INVALID'::character varying, 'NOT_AUTHORIZED'::character varying, 'RATE_LIMITED'::character varying, 'CLIENT_IN_DEBT'::character varying, 'SCANNER_SUSPENDED'::character varying])::text[])))
);


--
-- Name: qr_scan_events_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.qr_scan_events_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: qr_scan_events_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.qr_scan_events_id_seq OWNED BY public.qr_scan_events.id;


--
-- Name: reschedule_requests; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.reschedule_requests (
    id bigint NOT NULL,
    booking_id bigint NOT NULL,
    proposed_slot_id bigint NOT NULL,
    requested_by character varying(10) NOT NULL,
    status character varying(10) DEFAULT 'PENDING'::character varying NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    responded_at timestamp without time zone,
    CONSTRAINT reschedule_requests_requested_by_check CHECK (((requested_by)::text = ANY (ARRAY[('CLIENT'::character varying)::text, ('COACH'::character varying)::text]))),
    CONSTRAINT reschedule_requests_status_check CHECK (((status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('APPROVED'::character varying)::text, ('REJECTED'::character varying)::text])))
);


--
-- Name: reschedule_requests_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.reschedule_requests_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: reschedule_requests_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.reschedule_requests_id_seq OWNED BY public.reschedule_requests.id;


--
-- Name: session_count_options; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.session_count_options (
    id bigint NOT NULL,
    session_count integer NOT NULL,
    is_active boolean DEFAULT true NOT NULL
);


--
-- Name: session_count_options_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.session_count_options_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: session_count_options_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.session_count_options_id_seq OWNED BY public.session_count_options.id;


--
-- Name: session_notes; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.session_notes (
    id bigint NOT NULL,
    booking_id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    note_text character varying(2000) NOT NULL,
    created_at timestamp without time zone NOT NULL,
    updated_at timestamp without time zone
);


--
-- Name: session_notes_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.session_notes_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: session_notes_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.session_notes_id_seq OWNED BY public.session_notes.id;


--
-- Name: session_types; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.session_types (
    id bigint NOT NULL,
    name character varying(100) NOT NULL,
    category character varying(10) NOT NULL,
    is_active boolean DEFAULT true NOT NULL,
    CONSTRAINT session_types_category_check CHECK (((category)::text = ANY (ARRAY[('COACH'::character varying)::text, ('GYM'::character varying)::text])))
);


--
-- Name: session_types_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.session_types_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: session_types_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.session_types_id_seq OWNED BY public.session_types.id;


--
-- Name: specialties; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.specialties (
    id bigint NOT NULL,
    name character varying(100) NOT NULL,
    is_active boolean DEFAULT true NOT NULL
);


--
-- Name: specialties_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.specialties_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: specialties_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.specialties_id_seq OWNED BY public.specialties.id;


--
-- Name: template_exercises; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.template_exercises (
    id bigint NOT NULL,
    workout_template_id bigint NOT NULL,
    name character varying(150) NOT NULL,
    sets integer,
    reps integer,
    rest_seconds integer,
    notes character varying(500),
    order_index integer NOT NULL
);


--
-- Name: template_exercises_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.template_exercises_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: template_exercises_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.template_exercises_id_seq OWNED BY public.template_exercises.id;


--
-- Name: token_lot_movements; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.token_lot_movements (
    id bigint NOT NULL,
    transaction_id bigint NOT NULL,
    lot_id bigint NOT NULL,
    units integer NOT NULL,
    CONSTRAINT chk_tlm_units CHECK ((units <> 0))
);


--
-- Name: token_lot_movements_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.token_lot_movements_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: token_lot_movements_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.token_lot_movements_id_seq OWNED BY public.token_lot_movements.id;


--
-- Name: token_lots; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.token_lots (
    id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    source character varying(12) NOT NULL,
    token_purchase_id bigint,
    units_total integer NOT NULL,
    units_remaining integer NOT NULL,
    unit_value_egp numeric(10,2) NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    CONSTRAINT chk_token_lots_purchase CHECK ((((source)::text = 'PURCHASE'::text) = (token_purchase_id IS NOT NULL))),
    CONSTRAINT chk_token_lots_source CHECK (((source)::text = ANY ((ARRAY['PURCHASE'::character varying, 'ADMIN_CREDIT'::character varying])::text[]))),
    CONSTRAINT chk_token_lots_units CHECK (((units_total > 0) AND (units_remaining >= 0) AND (units_remaining <= units_total))),
    CONSTRAINT chk_token_lots_value CHECK ((unit_value_egp > (0)::numeric))
);


--
-- Name: token_lots_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.token_lots_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: token_lots_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.token_lots_id_seq OWNED BY public.token_lots.id;


--
-- Name: token_packages; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.token_packages (
    id bigint NOT NULL,
    tokens integer NOT NULL,
    price_egp numeric(10,2) NOT NULL,
    is_active boolean DEFAULT true NOT NULL,
    sort_order integer DEFAULT 0 NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    CONSTRAINT chk_token_packages_price CHECK ((price_egp > (0)::numeric)),
    CONSTRAINT chk_token_packages_tokens CHECK (((tokens > 0) AND (tokens <= 100000)))
);


--
-- Name: token_packages_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.token_packages_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: token_packages_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.token_packages_id_seq OWNED BY public.token_packages.id;


--
-- Name: token_purchases; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.token_purchases (
    id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    token_package_id bigint,
    tokens integer NOT NULL,
    price_egp numeric(10,2) NOT NULL,
    unit_value_egp numeric(10,2) NOT NULL,
    currency character varying(3) DEFAULT 'EGP'::character varying NOT NULL,
    status character varying(12) DEFAULT 'PENDING'::character varying NOT NULL,
    provider character varying(20) NOT NULL,
    provider_reference character varying(100),
    failure_reason character varying(500),
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    paid_at timestamp without time zone,
    CONSTRAINT chk_token_purchases_paid CHECK ((((status)::text = 'PAID'::text) = (paid_at IS NOT NULL))),
    CONSTRAINT chk_token_purchases_price CHECK ((price_egp > (0)::numeric)),
    CONSTRAINT chk_token_purchases_status CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'PAID'::character varying, 'FAILED'::character varying])::text[]))),
    CONSTRAINT chk_token_purchases_tokens CHECK ((tokens > 0)),
    CONSTRAINT chk_token_purchases_value CHECK ((unit_value_egp > (0)::numeric))
);


--
-- Name: token_purchases_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.token_purchases_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: token_purchases_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.token_purchases_id_seq OWNED BY public.token_purchases.id;


--
-- Name: token_settings; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.token_settings (
    id smallint DEFAULT 1 NOT NULL,
    token_value_egp numeric(10,2) NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_by bigint,
    CONSTRAINT chk_token_settings_single CHECK ((id = 1)),
    CONSTRAINT chk_token_settings_value CHECK ((token_value_egp > (0)::numeric))
);


--
-- Name: token_transactions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.token_transactions (
    id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    type character varying(14) NOT NULL,
    amount integer NOT NULL,
    balance_before integer NOT NULL,
    balance_after integer NOT NULL,
    egp_amount numeric(10,2),
    reference_type character varying(20),
    reference_id bigint,
    payment_id bigint,
    client_membership_id bigint,
    token_purchase_id bigint,
    description character varying(500),
    created_by bigint,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    CONSTRAINT chk_tt_balance CHECK (((balance_before >= 0) AND (balance_after >= 0) AND (balance_after = (balance_before + amount)))),
    CONSTRAINT chk_tt_purchase_ref CHECK ((((type)::text <> 'PURCHASE'::text) OR (token_purchase_id IS NOT NULL))),
    CONSTRAINT chk_tt_reason CHECK ((((type)::text <> ALL ((ARRAY['ADMIN_CREDIT'::character varying, 'ADMIN_DEBIT'::character varying, 'ADJUSTMENT'::character varying])::text[])) OR ((created_by IS NOT NULL) AND (description IS NOT NULL)))),
    CONSTRAINT chk_tt_reference_type CHECK (((reference_type IS NULL) OR ((reference_type)::text = ANY ((ARRAY['BOOKING'::character varying, 'CLASS_REGISTRATION'::character varying, 'CLIENT_PACKAGE'::character varying, 'CLIENT_MEMBERSHIP'::character varying, 'TOKEN_PURCHASE'::character varying])::text[])))),
    CONSTRAINT chk_tt_sign CHECK (((((type)::text = ANY ((ARRAY['PURCHASE'::character varying, 'ADMIN_CREDIT'::character varying])::text[])) AND (amount > 0)) OR (((type)::text = ANY ((ARRAY['PAYMENT'::character varying, 'ADMIN_DEBIT'::character varying])::text[])) AND (amount < 0)) OR (((type)::text = 'REFUND'::text) AND (amount >= 0)) OR (((type)::text = 'ADJUSTMENT'::text) AND (amount <> 0)))),
    CONSTRAINT chk_tt_spend_ref CHECK ((((type)::text <> ALL ((ARRAY['PAYMENT'::character varying, 'REFUND'::character varying])::text[])) OR ((reference_type IS NOT NULL) AND (reference_id IS NOT NULL) AND (egp_amount IS NOT NULL)))),
    CONSTRAINT chk_tt_type CHECK (((type)::text = ANY ((ARRAY['PURCHASE'::character varying, 'PAYMENT'::character varying, 'REFUND'::character varying, 'ADMIN_CREDIT'::character varying, 'ADMIN_DEBIT'::character varying, 'ADJUSTMENT'::character varying])::text[])))
);


--
-- Name: token_transactions_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.token_transactions_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: token_transactions_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.token_transactions_id_seq OWNED BY public.token_transactions.id;


--
-- Name: token_wallets; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.token_wallets (
    client_profile_id bigint NOT NULL,
    balance integer DEFAULT 0 NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    CONSTRAINT chk_token_wallets_balance CHECK ((balance >= 0))
);


--
-- Name: users; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.users (
    id bigint NOT NULL,
    google_id character varying(128),
    email character varying(255) NOT NULL,
    full_name character varying(150) NOT NULL,
    phone_number character varying(20),
    profile_image_url character varying(500),
    date_of_birth date,
    role character varying(20) NOT NULL,
    status character varying(20) DEFAULT 'ACTIVE'::character varying NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    password_hash character varying(255),
    gender character varying(10),
    suspension_reason character varying(500),
    suspended_until timestamp without time zone,
    auto_suspended boolean DEFAULT false NOT NULL,
    report_count integer DEFAULT 0 NOT NULL,
    suspended_at timestamp without time zone,
    CONSTRAINT users_gender_check CHECK (((gender)::text = ANY (ARRAY[('male'::character varying)::text, ('female'::character varying)::text]))),
    CONSTRAINT users_role_check CHECK (((role)::text = ANY (ARRAY[('CLIENT'::character varying)::text, ('COACH'::character varying)::text, ('GYM_MANAGER'::character varying)::text, ('ADMIN'::character varying)::text]))),
    CONSTRAINT users_status_check CHECK (((status)::text = ANY (ARRAY[('ACTIVE'::character varying)::text, ('SUSPENDED'::character varying)::text])))
);


--
-- Name: users_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.users_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: users_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.users_id_seq OWNED BY public.users.id;


--
-- Name: waitlist_entries; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.waitlist_entries (
    id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    target_type character varying(20) NOT NULL,
    availability_slot_id bigint,
    class_schedule_id bigint,
    status character varying(10) DEFAULT 'WAITING'::character varying NOT NULL,
    offer_expires_at timestamp without time zone,
    created_at timestamp without time zone DEFAULT now() NOT NULL
);


--
-- Name: waitlist_entries_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.waitlist_entries_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: waitlist_entries_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.waitlist_entries_id_seq OWNED BY public.waitlist_entries.id;


--
-- Name: working_hours; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.working_hours (
    id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    day_of_week character varying(10) NOT NULL,
    start_time time without time zone NOT NULL,
    end_time time without time zone NOT NULL,
    max_clients_per_slot integer DEFAULT 1 NOT NULL,
    slot_duration_minutes integer DEFAULT 60 NOT NULL,
    delivery_mode character varying(20) DEFAULT 'IN_PERSON'::character varying NOT NULL,
    CONSTRAINT chk_working_hours_delivery_mode CHECK (((delivery_mode)::text = ANY (ARRAY[('ONLINE'::character varying)::text, ('IN_PERSON'::character varying)::text]))),
    CONSTRAINT chk_working_hours_range CHECK ((end_time > start_time)),
    CONSTRAINT chk_working_hours_slot_duration CHECK (((slot_duration_minutes >= 5) AND (slot_duration_minutes <= 480))),
    CONSTRAINT working_hours_day_of_week_check CHECK (((day_of_week)::text = ANY (ARRAY[('MONDAY'::character varying)::text, ('TUESDAY'::character varying)::text, ('WEDNESDAY'::character varying)::text, ('THURSDAY'::character varying)::text, ('FRIDAY'::character varying)::text, ('SATURDAY'::character varying)::text, ('SUNDAY'::character varying)::text]))),
    CONSTRAINT working_hours_max_clients_per_slot_check CHECK ((max_clients_per_slot >= 1))
);


--
-- Name: working_hours_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.working_hours_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: working_hours_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.working_hours_id_seq OWNED BY public.working_hours.id;


--
-- Name: workout_logs; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.workout_logs (
    id bigint NOT NULL,
    booking_id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone
);


--
-- Name: workout_logs_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.workout_logs_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: workout_logs_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.workout_logs_id_seq OWNED BY public.workout_logs.id;


--
-- Name: workout_plan_requests; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.workout_plan_requests (
    id bigint NOT NULL,
    booking_id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    status character varying(10) DEFAULT 'PENDING'::character varying NOT NULL,
    note character varying(500),
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    responded_at timestamp without time zone,
    CONSTRAINT chk_workout_plan_requests_status CHECK (((status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('FULFILLED'::character varying)::text])))
);


--
-- Name: workout_plan_requests_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.workout_plan_requests_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: workout_plan_requests_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.workout_plan_requests_id_seq OWNED BY public.workout_plan_requests.id;


--
-- Name: workout_plans; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.workout_plans (
    id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    client_profile_id bigint NOT NULL,
    name character varying(150) NOT NULL,
    notes character varying(2000),
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    booking_id bigint NOT NULL
);


--
-- Name: workout_plans_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.workout_plans_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: workout_plans_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.workout_plans_id_seq OWNED BY public.workout_plans.id;


--
-- Name: workout_templates; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.workout_templates (
    id bigint NOT NULL,
    coach_profile_id bigint NOT NULL,
    name character varying(150) NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL
);


--
-- Name: workout_templates_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.workout_templates_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: workout_templates_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.workout_templates_id_seq OWNED BY public.workout_templates.id;


--
-- Name: appeals id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.appeals ALTER COLUMN id SET DEFAULT nextval('public.appeals_id_seq'::regclass);


--
-- Name: auth_sessions id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.auth_sessions ALTER COLUMN id SET DEFAULT nextval('public.auth_sessions_id_seq'::regclass);


--
-- Name: availability_slots id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.availability_slots ALTER COLUMN id SET DEFAULT nextval('public.availability_slots_id_seq'::regclass);


--
-- Name: banners id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.banners ALTER COLUMN id SET DEFAULT nextval('public.banners_id_seq'::regclass);


--
-- Name: booking_status_changes id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.booking_status_changes ALTER COLUMN id SET DEFAULT nextval('public.booking_status_changes_id_seq'::regclass);


--
-- Name: bookings id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bookings ALTER COLUMN id SET DEFAULT nextval('public.bookings_id_seq'::regclass);


--
-- Name: class_issue_reports id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.class_issue_reports ALTER COLUMN id SET DEFAULT nextval('public.class_issue_reports_id_seq'::regclass);


--
-- Name: class_registrations id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.class_registrations ALTER COLUMN id SET DEFAULT nextval('public.class_registrations_id_seq'::regclass);


--
-- Name: class_schedules id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.class_schedules ALTER COLUMN id SET DEFAULT nextval('public.class_schedules_id_seq'::regclass);


--
-- Name: client_memberships id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_memberships ALTER COLUMN id SET DEFAULT nextval('public.client_memberships_id_seq'::regclass);


--
-- Name: client_packages id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_packages ALTER COLUMN id SET DEFAULT nextval('public.client_packages_id_seq'::regclass);


--
-- Name: client_previous_trainers id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_previous_trainers ALTER COLUMN id SET DEFAULT nextval('public.client_previous_trainers_id_seq'::regclass);


--
-- Name: client_profiles id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_profiles ALTER COLUMN id SET DEFAULT nextval('public.client_profiles_id_seq'::regclass);


--
-- Name: client_training_gyms id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_training_gyms ALTER COLUMN id SET DEFAULT nextval('public.client_training_gyms_id_seq'::regclass);


--
-- Name: coach_applications id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_applications ALTER COLUMN id SET DEFAULT nextval('public.coach_applications_id_seq'::regclass);


--
-- Name: coach_certifications id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_certifications ALTER COLUMN id SET DEFAULT nextval('public.coach_certifications_id_seq'::regclass);


--
-- Name: coach_inquiries id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_inquiries ALTER COLUMN id SET DEFAULT nextval('public.coach_inquiries_id_seq'::regclass);


--
-- Name: coach_packages id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_packages ALTER COLUMN id SET DEFAULT nextval('public.coach_packages_id_seq'::regclass);


--
-- Name: coach_portfolio_photos id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_portfolio_photos ALTER COLUMN id SET DEFAULT nextval('public.coach_portfolio_photos_id_seq'::regclass);


--
-- Name: coach_profiles id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_profiles ALTER COLUMN id SET DEFAULT nextval('public.coach_profiles_id_seq'::regclass);


--
-- Name: coach_ratings id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_ratings ALTER COLUMN id SET DEFAULT nextval('public.coach_ratings_id_seq'::regclass);


--
-- Name: coach_training_history id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_training_history ALTER COLUMN id SET DEFAULT nextval('public.coach_training_history_id_seq'::regclass);


--
-- Name: diet_food_items id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.diet_food_items ALTER COLUMN id SET DEFAULT nextval('public.diet_food_items_id_seq'::regclass);


--
-- Name: diet_plan_requests id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.diet_plan_requests ALTER COLUMN id SET DEFAULT nextval('public.diet_plan_requests_id_seq'::regclass);


--
-- Name: diet_plans id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.diet_plans ALTER COLUMN id SET DEFAULT nextval('public.diet_plans_id_seq'::regclass);


--
-- Name: diet_template_items id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.diet_template_items ALTER COLUMN id SET DEFAULT nextval('public.diet_template_items_id_seq'::regclass);


--
-- Name: diet_templates id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.diet_templates ALTER COLUMN id SET DEFAULT nextval('public.diet_templates_id_seq'::regclass);


--
-- Name: disputes id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.disputes ALTER COLUMN id SET DEFAULT nextval('public.disputes_id_seq'::regclass);


--
-- Name: exercises id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.exercises ALTER COLUMN id SET DEFAULT nextval('public.exercises_id_seq'::regclass);


--
-- Name: financial_transactions id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.financial_transactions ALTER COLUMN id SET DEFAULT nextval('public.financial_transactions_id_seq'::regclass);


--
-- Name: fitness_connections id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.fitness_connections ALTER COLUMN id SET DEFAULT nextval('public.fitness_connections_id_seq'::regclass);


--
-- Name: grocery_items id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.grocery_items ALTER COLUMN id SET DEFAULT nextval('public.grocery_items_id_seq'::regclass);


--
-- Name: grocery_list_requests id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.grocery_list_requests ALTER COLUMN id SET DEFAULT nextval('public.grocery_list_requests_id_seq'::regclass);


--
-- Name: grocery_lists id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.grocery_lists ALTER COLUMN id SET DEFAULT nextval('public.grocery_lists_id_seq'::regclass);


--
-- Name: grocery_template_items id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.grocery_template_items ALTER COLUMN id SET DEFAULT nextval('public.grocery_template_items_id_seq'::regclass);


--
-- Name: grocery_templates id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.grocery_templates ALTER COLUMN id SET DEFAULT nextval('public.grocery_templates_id_seq'::regclass);


--
-- Name: gym_area_links id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_area_links ALTER COLUMN id SET DEFAULT nextval('public.gym_area_links_id_seq'::regclass);


--
-- Name: gym_areas id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_areas ALTER COLUMN id SET DEFAULT nextval('public.gym_areas_id_seq'::regclass);


--
-- Name: gym_invitations id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_invitations ALTER COLUMN id SET DEFAULT nextval('public.gym_invitations_id_seq'::regclass);


--
-- Name: gym_positions id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_positions ALTER COLUMN id SET DEFAULT nextval('public.gym_positions_id_seq'::regclass);


--
-- Name: gym_ratings id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_ratings ALTER COLUMN id SET DEFAULT nextval('public.gym_ratings_id_seq'::regclass);


--
-- Name: gym_tours id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_tours ALTER COLUMN id SET DEFAULT nextval('public.gym_tours_id_seq'::regclass);


--
-- Name: gyms id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gyms ALTER COLUMN id SET DEFAULT nextval('public.gyms_id_seq'::regclass);


--
-- Name: health_metric_annotations id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.health_metric_annotations ALTER COLUMN id SET DEFAULT nextval('public.health_metric_annotations_id_seq'::regclass);


--
-- Name: health_metrics id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.health_metrics ALTER COLUMN id SET DEFAULT nextval('public.health_metrics_id_seq'::regclass);


--
-- Name: health_notes id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.health_notes ALTER COLUMN id SET DEFAULT nextval('public.health_notes_id_seq'::regclass);


--
-- Name: idempotency_keys id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.idempotency_keys ALTER COLUMN id SET DEFAULT nextval('public.idempotency_keys_id_seq'::regclass);


--
-- Name: logged_exercises id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.logged_exercises ALTER COLUMN id SET DEFAULT nextval('public.logged_exercises_id_seq'::regclass);


--
-- Name: loyalty_perk_redemptions id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.loyalty_perk_redemptions ALTER COLUMN id SET DEFAULT nextval('public.loyalty_perk_redemptions_id_seq'::regclass);


--
-- Name: loyalty_perks id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.loyalty_perks ALTER COLUMN id SET DEFAULT nextval('public.loyalty_perks_id_seq'::regclass);


--
-- Name: membership_tiers id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.membership_tiers ALTER COLUMN id SET DEFAULT nextval('public.membership_tiers_id_seq'::regclass);


--
-- Name: notifications id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notifications ALTER COLUMN id SET DEFAULT nextval('public.notifications_id_seq'::regclass);


--
-- Name: oauth_accounts id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.oauth_accounts ALTER COLUMN id SET DEFAULT nextval('public.oauth_accounts_id_seq'::regclass);


--
-- Name: oauth_states id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.oauth_states ALTER COLUMN id SET DEFAULT nextval('public.oauth_states_id_seq'::regclass);


--
-- Name: package_cancellation_decisions id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_cancellation_decisions ALTER COLUMN id SET DEFAULT nextval('public.package_cancellation_decisions_id_seq'::regclass);


--
-- Name: package_conversations id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_conversations ALTER COLUMN id SET DEFAULT nextval('public.package_conversations_id_seq'::regclass);


--
-- Name: package_messages id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_messages ALTER COLUMN id SET DEFAULT nextval('public.package_messages_id_seq'::regclass);


--
-- Name: package_ratings id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_ratings ALTER COLUMN id SET DEFAULT nextval('public.package_ratings_id_seq'::regclass);


--
-- Name: package_visits id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_visits ALTER COLUMN id SET DEFAULT nextval('public.package_visits_id_seq'::regclass);


--
-- Name: password_reset_tokens id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.password_reset_tokens ALTER COLUMN id SET DEFAULT nextval('public.password_reset_tokens_id_seq'::regclass);


--
-- Name: payments id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments ALTER COLUMN id SET DEFAULT nextval('public.payments_id_seq'::regclass);


--
-- Name: payout_events id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payout_events ALTER COLUMN id SET DEFAULT nextval('public.payout_events_id_seq'::regclass);


--
-- Name: penalty_appeals id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.penalty_appeals ALTER COLUMN id SET DEFAULT nextval('public.penalty_appeals_id_seq'::regclass);


--
-- Name: penalty_charges id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.penalty_charges ALTER COLUMN id SET DEFAULT nextval('public.penalty_charges_id_seq'::regclass);


--
-- Name: promo_code_redemptions id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.promo_code_redemptions ALTER COLUMN id SET DEFAULT nextval('public.promo_code_redemptions_id_seq'::regclass);


--
-- Name: promo_codes id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.promo_codes ALTER COLUMN id SET DEFAULT nextval('public.promo_codes_id_seq'::regclass);


--
-- Name: provider_events id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.provider_events ALTER COLUMN id SET DEFAULT nextval('public.provider_events_id_seq'::regclass);


--
-- Name: qr_credentials id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.qr_credentials ALTER COLUMN id SET DEFAULT nextval('public.qr_credentials_id_seq'::regclass);


--
-- Name: qr_scan_events id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.qr_scan_events ALTER COLUMN id SET DEFAULT nextval('public.qr_scan_events_id_seq'::regclass);


--
-- Name: reschedule_requests id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.reschedule_requests ALTER COLUMN id SET DEFAULT nextval('public.reschedule_requests_id_seq'::regclass);


--
-- Name: session_count_options id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.session_count_options ALTER COLUMN id SET DEFAULT nextval('public.session_count_options_id_seq'::regclass);


--
-- Name: session_notes id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.session_notes ALTER COLUMN id SET DEFAULT nextval('public.session_notes_id_seq'::regclass);


--
-- Name: session_types id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.session_types ALTER COLUMN id SET DEFAULT nextval('public.session_types_id_seq'::regclass);


--
-- Name: specialties id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.specialties ALTER COLUMN id SET DEFAULT nextval('public.specialties_id_seq'::regclass);


--
-- Name: template_exercises id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.template_exercises ALTER COLUMN id SET DEFAULT nextval('public.template_exercises_id_seq'::regclass);


--
-- Name: token_lot_movements id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_lot_movements ALTER COLUMN id SET DEFAULT nextval('public.token_lot_movements_id_seq'::regclass);


--
-- Name: token_lots id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_lots ALTER COLUMN id SET DEFAULT nextval('public.token_lots_id_seq'::regclass);


--
-- Name: token_packages id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_packages ALTER COLUMN id SET DEFAULT nextval('public.token_packages_id_seq'::regclass);


--
-- Name: token_purchases id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_purchases ALTER COLUMN id SET DEFAULT nextval('public.token_purchases_id_seq'::regclass);


--
-- Name: token_transactions id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_transactions ALTER COLUMN id SET DEFAULT nextval('public.token_transactions_id_seq'::regclass);


--
-- Name: users id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users ALTER COLUMN id SET DEFAULT nextval('public.users_id_seq'::regclass);


--
-- Name: waitlist_entries id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.waitlist_entries ALTER COLUMN id SET DEFAULT nextval('public.waitlist_entries_id_seq'::regclass);


--
-- Name: working_hours id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.working_hours ALTER COLUMN id SET DEFAULT nextval('public.working_hours_id_seq'::regclass);


--
-- Name: workout_logs id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.workout_logs ALTER COLUMN id SET DEFAULT nextval('public.workout_logs_id_seq'::regclass);


--
-- Name: workout_plan_requests id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.workout_plan_requests ALTER COLUMN id SET DEFAULT nextval('public.workout_plan_requests_id_seq'::regclass);


--
-- Name: workout_plans id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.workout_plans ALTER COLUMN id SET DEFAULT nextval('public.workout_plans_id_seq'::regclass);


--
-- Name: workout_templates id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.workout_templates ALTER COLUMN id SET DEFAULT nextval('public.workout_templates_id_seq'::regclass);


--
-- Name: appeals appeals_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.appeals
    ADD CONSTRAINT appeals_pkey PRIMARY KEY (id);


--
-- Name: auth_sessions auth_sessions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.auth_sessions
    ADD CONSTRAINT auth_sessions_pkey PRIMARY KEY (id);


--
-- Name: auth_sessions auth_sessions_token_hash_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.auth_sessions
    ADD CONSTRAINT auth_sessions_token_hash_key UNIQUE (token_hash);


--
-- Name: availability_slots availability_slots_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.availability_slots
    ADD CONSTRAINT availability_slots_pkey PRIMARY KEY (id);


--
-- Name: banners banners_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.banners
    ADD CONSTRAINT banners_pkey PRIMARY KEY (id);


--
-- Name: booking_status_changes booking_status_changes_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.booking_status_changes
    ADD CONSTRAINT booking_status_changes_pkey PRIMARY KEY (id);


--
-- Name: bookings bookings_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bookings
    ADD CONSTRAINT bookings_pkey PRIMARY KEY (id);


--
-- Name: class_issue_reports class_issue_reports_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.class_issue_reports
    ADD CONSTRAINT class_issue_reports_pkey PRIMARY KEY (id);


--
-- Name: class_registrations class_registrations_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.class_registrations
    ADD CONSTRAINT class_registrations_pkey PRIMARY KEY (id);


--
-- Name: class_schedules class_schedules_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.class_schedules
    ADD CONSTRAINT class_schedules_pkey PRIMARY KEY (id);


--
-- Name: client_fitness_goals client_fitness_goals_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_fitness_goals
    ADD CONSTRAINT client_fitness_goals_pkey PRIMARY KEY (client_profile_id, specialty_id);


--
-- Name: client_memberships client_memberships_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_memberships
    ADD CONSTRAINT client_memberships_pkey PRIMARY KEY (id);


--
-- Name: client_packages client_packages_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_packages
    ADD CONSTRAINT client_packages_pkey PRIMARY KEY (id);


--
-- Name: client_previous_trainers client_previous_trainers_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_previous_trainers
    ADD CONSTRAINT client_previous_trainers_pkey PRIMARY KEY (id);


--
-- Name: client_profiles client_profiles_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_profiles
    ADD CONSTRAINT client_profiles_pkey PRIMARY KEY (id);


--
-- Name: client_training_gyms client_training_gyms_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_training_gyms
    ADD CONSTRAINT client_training_gyms_pkey PRIMARY KEY (id);


--
-- Name: coach_applications coach_applications_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_applications
    ADD CONSTRAINT coach_applications_pkey PRIMARY KEY (id);


--
-- Name: coach_certifications coach_certifications_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_certifications
    ADD CONSTRAINT coach_certifications_pkey PRIMARY KEY (id);


--
-- Name: coach_inquiries coach_inquiries_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_inquiries
    ADD CONSTRAINT coach_inquiries_pkey PRIMARY KEY (id);


--
-- Name: coach_packages coach_packages_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_packages
    ADD CONSTRAINT coach_packages_pkey PRIMARY KEY (id);


--
-- Name: coach_portfolio_photos coach_portfolio_photos_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_portfolio_photos
    ADD CONSTRAINT coach_portfolio_photos_pkey PRIMARY KEY (id);


--
-- Name: coach_profiles coach_profiles_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_profiles
    ADD CONSTRAINT coach_profiles_pkey PRIMARY KEY (id);


--
-- Name: coach_ratings coach_ratings_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_ratings
    ADD CONSTRAINT coach_ratings_pkey PRIMARY KEY (id);


--
-- Name: coach_session_pricing coach_session_pricing_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_session_pricing
    ADD CONSTRAINT coach_session_pricing_pkey PRIMARY KEY (coach_profile_id, session_type_id);


--
-- Name: coach_specialties coach_specialties_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_specialties
    ADD CONSTRAINT coach_specialties_pkey PRIMARY KEY (coach_profile_id, specialty_id);


--
-- Name: coach_training_history coach_training_history_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_training_history
    ADD CONSTRAINT coach_training_history_pkey PRIMARY KEY (id);


--
-- Name: diet_food_items diet_food_items_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.diet_food_items
    ADD CONSTRAINT diet_food_items_pkey PRIMARY KEY (id);


--
-- Name: diet_plan_requests diet_plan_requests_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.diet_plan_requests
    ADD CONSTRAINT diet_plan_requests_pkey PRIMARY KEY (id);


--
-- Name: diet_plans diet_plans_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.diet_plans
    ADD CONSTRAINT diet_plans_pkey PRIMARY KEY (id);


--
-- Name: diet_template_items diet_template_items_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.diet_template_items
    ADD CONSTRAINT diet_template_items_pkey PRIMARY KEY (id);


--
-- Name: diet_templates diet_templates_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.diet_templates
    ADD CONSTRAINT diet_templates_pkey PRIMARY KEY (id);


--
-- Name: disputes disputes_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.disputes
    ADD CONSTRAINT disputes_pkey PRIMARY KEY (id);


--
-- Name: exercises exercises_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.exercises
    ADD CONSTRAINT exercises_pkey PRIMARY KEY (id);


--
-- Name: files files_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.files
    ADD CONSTRAINT files_pkey PRIMARY KEY (id);


--
-- Name: financial_transactions financial_transactions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.financial_transactions
    ADD CONSTRAINT financial_transactions_pkey PRIMARY KEY (id);


--
-- Name: financial_transactions financial_transactions_reference_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.financial_transactions
    ADD CONSTRAINT financial_transactions_reference_key UNIQUE (reference);


--
-- Name: fitness_connections fitness_connections_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.fitness_connections
    ADD CONSTRAINT fitness_connections_pkey PRIMARY KEY (id);


--
-- Name: grocery_items grocery_items_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.grocery_items
    ADD CONSTRAINT grocery_items_pkey PRIMARY KEY (id);


--
-- Name: grocery_list_requests grocery_list_requests_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.grocery_list_requests
    ADD CONSTRAINT grocery_list_requests_pkey PRIMARY KEY (id);


--
-- Name: grocery_lists grocery_lists_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.grocery_lists
    ADD CONSTRAINT grocery_lists_pkey PRIMARY KEY (id);


--
-- Name: grocery_template_items grocery_template_items_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.grocery_template_items
    ADD CONSTRAINT grocery_template_items_pkey PRIMARY KEY (id);


--
-- Name: grocery_templates grocery_templates_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.grocery_templates
    ADD CONSTRAINT grocery_templates_pkey PRIMARY KEY (id);


--
-- Name: gym_area_links gym_area_links_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_area_links
    ADD CONSTRAINT gym_area_links_pkey PRIMARY KEY (id);


--
-- Name: gym_areas gym_areas_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_areas
    ADD CONSTRAINT gym_areas_pkey PRIMARY KEY (id);


--
-- Name: gym_invitations gym_invitations_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_invitations
    ADD CONSTRAINT gym_invitations_pkey PRIMARY KEY (id);


--
-- Name: gym_positions gym_positions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_positions
    ADD CONSTRAINT gym_positions_pkey PRIMARY KEY (id);


--
-- Name: gym_ratings gym_ratings_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_ratings
    ADD CONSTRAINT gym_ratings_pkey PRIMARY KEY (id);


--
-- Name: gym_session_pricing gym_session_pricing_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_session_pricing
    ADD CONSTRAINT gym_session_pricing_pkey PRIMARY KEY (gym_id, session_type_id);


--
-- Name: gym_tours gym_tours_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_tours
    ADD CONSTRAINT gym_tours_pkey PRIMARY KEY (id);


--
-- Name: gyms gyms_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gyms
    ADD CONSTRAINT gyms_pkey PRIMARY KEY (id);


--
-- Name: health_metric_annotations health_metric_annotations_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.health_metric_annotations
    ADD CONSTRAINT health_metric_annotations_pkey PRIMARY KEY (id);


--
-- Name: health_metrics health_metrics_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.health_metrics
    ADD CONSTRAINT health_metrics_pkey PRIMARY KEY (id);


--
-- Name: health_notes health_notes_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.health_notes
    ADD CONSTRAINT health_notes_pkey PRIMARY KEY (id);


--
-- Name: hero_slides hero_slides_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.hero_slides
    ADD CONSTRAINT hero_slides_pkey PRIMARY KEY (slot);


--
-- Name: idempotency_keys idempotency_keys_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.idempotency_keys
    ADD CONSTRAINT idempotency_keys_pkey PRIMARY KEY (id);


--
-- Name: leaderboard_state leaderboard_state_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.leaderboard_state
    ADD CONSTRAINT leaderboard_state_pkey PRIMARY KEY (id);


--
-- Name: logged_exercises logged_exercises_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.logged_exercises
    ADD CONSTRAINT logged_exercises_pkey PRIMARY KEY (id);


--
-- Name: loyalty_perk_redemptions loyalty_perk_redemptions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.loyalty_perk_redemptions
    ADD CONSTRAINT loyalty_perk_redemptions_pkey PRIMARY KEY (id);


--
-- Name: loyalty_perks loyalty_perks_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.loyalty_perks
    ADD CONSTRAINT loyalty_perks_pkey PRIMARY KEY (id);


--
-- Name: membership_tiers membership_tiers_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.membership_tiers
    ADD CONSTRAINT membership_tiers_pkey PRIMARY KEY (id);


--
-- Name: notifications notifications_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notifications
    ADD CONSTRAINT notifications_pkey PRIMARY KEY (id);


--
-- Name: oauth_accounts oauth_accounts_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.oauth_accounts
    ADD CONSTRAINT oauth_accounts_pkey PRIMARY KEY (id);


--
-- Name: oauth_states oauth_states_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.oauth_states
    ADD CONSTRAINT oauth_states_pkey PRIMARY KEY (id);


--
-- Name: package_cancellation_decisions package_cancellation_decisions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_cancellation_decisions
    ADD CONSTRAINT package_cancellation_decisions_pkey PRIMARY KEY (id);


--
-- Name: package_conversations package_conversations_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_conversations
    ADD CONSTRAINT package_conversations_pkey PRIMARY KEY (id);


--
-- Name: package_messages package_messages_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_messages
    ADD CONSTRAINT package_messages_pkey PRIMARY KEY (id);


--
-- Name: package_ratings package_ratings_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_ratings
    ADD CONSTRAINT package_ratings_pkey PRIMARY KEY (id);


--
-- Name: package_visits package_visits_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_visits
    ADD CONSTRAINT package_visits_pkey PRIMARY KEY (id);


--
-- Name: package_visits package_visits_qr_credential_id_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_visits
    ADD CONSTRAINT package_visits_qr_credential_id_key UNIQUE (qr_credential_id);


--
-- Name: password_reset_tokens password_reset_tokens_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.password_reset_tokens
    ADD CONSTRAINT password_reset_tokens_pkey PRIMARY KEY (id);


--
-- Name: password_reset_tokens password_reset_tokens_token_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.password_reset_tokens
    ADD CONSTRAINT password_reset_tokens_token_key UNIQUE (token);


--
-- Name: payments payments_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_pkey PRIMARY KEY (id);


--
-- Name: payout_events payout_events_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payout_events
    ADD CONSTRAINT payout_events_pkey PRIMARY KEY (id);


--
-- Name: penalty_appeals penalty_appeals_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.penalty_appeals
    ADD CONSTRAINT penalty_appeals_pkey PRIMARY KEY (id);


--
-- Name: penalty_charges penalty_charges_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.penalty_charges
    ADD CONSTRAINT penalty_charges_pkey PRIMARY KEY (id);


--
-- Name: platform_account platform_account_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.platform_account
    ADD CONSTRAINT platform_account_pkey PRIMARY KEY (id);


--
-- Name: promo_code_clients promo_code_clients_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.promo_code_clients
    ADD CONSTRAINT promo_code_clients_pkey PRIMARY KEY (promo_code_id, client_profile_id);


--
-- Name: promo_code_redemptions promo_code_redemptions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.promo_code_redemptions
    ADD CONSTRAINT promo_code_redemptions_pkey PRIMARY KEY (id);


--
-- Name: promo_codes promo_codes_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.promo_codes
    ADD CONSTRAINT promo_codes_pkey PRIMARY KEY (id);


--
-- Name: provider_events provider_events_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.provider_events
    ADD CONSTRAINT provider_events_pkey PRIMARY KEY (id);


--
-- Name: qr_credentials qr_credentials_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.qr_credentials
    ADD CONSTRAINT qr_credentials_pkey PRIMARY KEY (id);


--
-- Name: qr_credentials qr_credentials_public_id_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.qr_credentials
    ADD CONSTRAINT qr_credentials_public_id_key UNIQUE (public_id);


--
-- Name: qr_credentials qr_credentials_token_hash_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.qr_credentials
    ADD CONSTRAINT qr_credentials_token_hash_key UNIQUE (token_hash);


--
-- Name: qr_scan_events qr_scan_events_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.qr_scan_events
    ADD CONSTRAINT qr_scan_events_pkey PRIMARY KEY (id);


--
-- Name: reschedule_requests reschedule_requests_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.reschedule_requests
    ADD CONSTRAINT reschedule_requests_pkey PRIMARY KEY (id);


--
-- Name: session_count_options session_count_options_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.session_count_options
    ADD CONSTRAINT session_count_options_pkey PRIMARY KEY (id);


--
-- Name: session_count_options session_count_options_session_count_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.session_count_options
    ADD CONSTRAINT session_count_options_session_count_key UNIQUE (session_count);


--
-- Name: session_notes session_notes_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.session_notes
    ADD CONSTRAINT session_notes_pkey PRIMARY KEY (id);


--
-- Name: session_types session_types_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.session_types
    ADD CONSTRAINT session_types_pkey PRIMARY KEY (id);


--
-- Name: specialties specialties_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.specialties
    ADD CONSTRAINT specialties_pkey PRIMARY KEY (id);


--
-- Name: template_exercises template_exercises_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.template_exercises
    ADD CONSTRAINT template_exercises_pkey PRIMARY KEY (id);


--
-- Name: token_lot_movements token_lot_movements_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_lot_movements
    ADD CONSTRAINT token_lot_movements_pkey PRIMARY KEY (id);


--
-- Name: token_lots token_lots_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_lots
    ADD CONSTRAINT token_lots_pkey PRIMARY KEY (id);


--
-- Name: token_packages token_packages_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_packages
    ADD CONSTRAINT token_packages_pkey PRIMARY KEY (id);


--
-- Name: token_purchases token_purchases_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_purchases
    ADD CONSTRAINT token_purchases_pkey PRIMARY KEY (id);


--
-- Name: token_settings token_settings_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_settings
    ADD CONSTRAINT token_settings_pkey PRIMARY KEY (id);


--
-- Name: token_transactions token_transactions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_transactions
    ADD CONSTRAINT token_transactions_pkey PRIMARY KEY (id);


--
-- Name: token_wallets token_wallets_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_wallets
    ADD CONSTRAINT token_wallets_pkey PRIMARY KEY (client_profile_id);


--
-- Name: client_profiles uq_client_profiles_referral_code; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_profiles
    ADD CONSTRAINT uq_client_profiles_referral_code UNIQUE (referral_code);


--
-- Name: client_profiles uq_client_profiles_user; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_profiles
    ADD CONSTRAINT uq_client_profiles_user UNIQUE (user_id);


--
-- Name: coach_profiles uq_coach_profiles_user; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_profiles
    ADD CONSTRAINT uq_coach_profiles_user UNIQUE (user_id);


--
-- Name: coach_ratings uq_coach_ratings_booking; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_ratings
    ADD CONSTRAINT uq_coach_ratings_booking UNIQUE (booking_id);


--
-- Name: coach_ratings uq_coach_ratings_class_registration; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_ratings
    ADD CONSTRAINT uq_coach_ratings_class_registration UNIQUE (class_registration_id);


--
-- Name: gym_area_links uq_gym_area_links_target; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_area_links
    ADD CONSTRAINT uq_gym_area_links_target UNIQUE (from_area_id, to_area_id);


--
-- Name: gym_ratings uq_gym_ratings_class_reg; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_ratings
    ADD CONSTRAINT uq_gym_ratings_class_reg UNIQUE (class_registration_id);


--
-- Name: gym_tours uq_gym_tours_gym; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_tours
    ADD CONSTRAINT uq_gym_tours_gym UNIQUE (gym_id);


--
-- Name: package_ratings uq_package_ratings_client_package; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_ratings
    ADD CONSTRAINT uq_package_ratings_client_package UNIQUE (client_package_id);


--
-- Name: payments uq_payments_booking; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT uq_payments_booking UNIQUE (booking_id);


--
-- Name: package_cancellation_decisions uq_pkg_cancel_decision_booking; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_cancellation_decisions
    ADD CONSTRAINT uq_pkg_cancel_decision_booking UNIQUE (booking_id);


--
-- Name: package_conversations uq_pkg_conv_package_coach; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_conversations
    ADD CONSTRAINT uq_pkg_conv_package_coach UNIQUE (client_package_id, coach_profile_id);


--
-- Name: promo_codes uq_promo_codes_code; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.promo_codes
    ADD CONSTRAINT uq_promo_codes_code UNIQUE (code);


--
-- Name: session_notes uq_session_notes_booking; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.session_notes
    ADD CONSTRAINT uq_session_notes_booking UNIQUE (booking_id);


--
-- Name: session_types uq_session_type_name_category; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.session_types
    ADD CONSTRAINT uq_session_type_name_category UNIQUE (name, category);


--
-- Name: specialties uq_specialties_name; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.specialties
    ADD CONSTRAINT uq_specialties_name UNIQUE (name);


--
-- Name: users uq_users_google_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT uq_users_google_id UNIQUE (google_id);


--
-- Name: working_hours uq_working_hours_day_mode; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.working_hours
    ADD CONSTRAINT uq_working_hours_day_mode UNIQUE (coach_profile_id, day_of_week, delivery_mode);


--
-- Name: workout_plans uq_workout_plans_booking; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.workout_plans
    ADD CONSTRAINT uq_workout_plans_booking UNIQUE (booking_id);


--
-- Name: users users_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_pkey PRIMARY KEY (id);


--
-- Name: waitlist_entries waitlist_entries_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.waitlist_entries
    ADD CONSTRAINT waitlist_entries_pkey PRIMARY KEY (id);


--
-- Name: working_hours working_hours_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.working_hours
    ADD CONSTRAINT working_hours_pkey PRIMARY KEY (id);


--
-- Name: workout_logs workout_logs_booking_id_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.workout_logs
    ADD CONSTRAINT workout_logs_booking_id_key UNIQUE (booking_id);


--
-- Name: workout_logs workout_logs_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.workout_logs
    ADD CONSTRAINT workout_logs_pkey PRIMARY KEY (id);


--
-- Name: workout_plan_requests workout_plan_requests_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.workout_plan_requests
    ADD CONSTRAINT workout_plan_requests_pkey PRIMARY KEY (id);


--
-- Name: workout_plans workout_plans_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.workout_plans
    ADD CONSTRAINT workout_plans_pkey PRIMARY KEY (id);


--
-- Name: workout_templates workout_templates_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.workout_templates
    ADD CONSTRAINT workout_templates_pkey PRIMARY KEY (id);


--
-- Name: idx_appeals_user_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_appeals_user_id ON public.appeals USING btree (user_id);


--
-- Name: idx_auth_sessions_live; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_auth_sessions_live ON public.auth_sessions USING btree (expires_at) WHERE (revoked_at IS NULL);


--
-- Name: idx_auth_sessions_user; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_auth_sessions_user ON public.auth_sessions USING btree (user_id);


--
-- Name: idx_availability_slots_coach_date; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_availability_slots_coach_date ON public.availability_slots USING btree (coach_profile_id, slot_date);


--
-- Name: idx_availability_slots_is_booked; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_availability_slots_is_booked ON public.availability_slots USING btree (is_booked);


--
-- Name: idx_banners_audience_lang_order; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_banners_audience_lang_order ON public.banners USING btree (audience, language, status, display_order);


--
-- Name: idx_booking_status_changes_actor; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_booking_status_changes_actor ON public.booking_status_changes USING btree (actor_user_id);


--
-- Name: idx_booking_status_changes_booking; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_booking_status_changes_booking ON public.booking_status_changes USING btree (booking_id);


--
-- Name: idx_booking_status_changes_class_reg; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_booking_status_changes_class_reg ON public.booking_status_changes USING btree (class_registration_id);


--
-- Name: idx_bookings_client; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_bookings_client ON public.bookings USING btree (client_profile_id);


--
-- Name: idx_bookings_client_membership_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_bookings_client_membership_id ON public.bookings USING btree (client_membership_id);


--
-- Name: idx_bookings_client_package_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_bookings_client_package_id ON public.bookings USING btree (client_package_id);


--
-- Name: idx_bookings_coach; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_bookings_coach ON public.bookings USING btree (coach_profile_id);


--
-- Name: idx_bookings_scheduled_start; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_bookings_scheduled_start ON public.bookings USING btree (scheduled_start);


--
-- Name: idx_bookings_session_type_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_bookings_session_type_id ON public.bookings USING btree (session_type_id);


--
-- Name: idx_bookings_slot; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_bookings_slot ON public.bookings USING btree (availability_slot_id);


--
-- Name: idx_bookings_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_bookings_status ON public.bookings USING btree (status);


--
-- Name: idx_class_issue_reports_class_schedule_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_class_issue_reports_class_schedule_id ON public.class_issue_reports USING btree (class_schedule_id);


--
-- Name: idx_class_issue_reports_gym_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_class_issue_reports_gym_id ON public.class_issue_reports USING btree (gym_id);


--
-- Name: idx_class_registrations_client; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_class_registrations_client ON public.class_registrations USING btree (client_profile_id);


--
-- Name: idx_class_registrations_membership; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_class_registrations_membership ON public.class_registrations USING btree (client_membership_id);


--
-- Name: idx_class_registrations_schedule; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_class_registrations_schedule ON public.class_registrations USING btree (class_schedule_id);


--
-- Name: idx_class_schedules_coach; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_class_schedules_coach ON public.class_schedules USING btree (coach_profile_id);


--
-- Name: idx_class_schedules_gym_date; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_class_schedules_gym_date ON public.class_schedules USING btree (gym_id, class_date);


--
-- Name: idx_class_schedules_session_type_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_class_schedules_session_type_id ON public.class_schedules USING btree (session_type_id);


--
-- Name: idx_class_schedules_unassigned_suspended_coach_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_class_schedules_unassigned_suspended_coach_id ON public.class_schedules USING btree (unassigned_suspended_coach_id);


--
-- Name: idx_client_fitness_goals_specialty_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_client_fitness_goals_specialty_id ON public.client_fitness_goals USING btree (specialty_id);


--
-- Name: idx_client_memberships_client_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_client_memberships_client_profile_id ON public.client_memberships USING btree (client_profile_id);


--
-- Name: idx_client_memberships_gym_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_client_memberships_gym_id ON public.client_memberships USING btree (gym_id);


--
-- Name: idx_client_memberships_membership_tier_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_client_memberships_membership_tier_id ON public.client_memberships USING btree (membership_tier_id);


--
-- Name: idx_client_packages_client_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_client_packages_client_profile_id ON public.client_packages USING btree (client_profile_id);


--
-- Name: idx_client_packages_coach_package_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_client_packages_coach_package_id ON public.client_packages USING btree (coach_package_id);


--
-- Name: idx_client_packages_coach_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_client_packages_coach_profile_id ON public.client_packages USING btree (coach_profile_id);


--
-- Name: idx_client_previous_trainers_client_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_client_previous_trainers_client_profile_id ON public.client_previous_trainers USING btree (client_profile_id);


--
-- Name: idx_client_previous_trainers_coach_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_client_previous_trainers_coach_profile_id ON public.client_previous_trainers USING btree (coach_profile_id);


--
-- Name: idx_client_training_gyms_client_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_client_training_gyms_client_profile_id ON public.client_training_gyms USING btree (client_profile_id);


--
-- Name: idx_client_training_gyms_gym_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_client_training_gyms_gym_id ON public.client_training_gyms USING btree (gym_id);


--
-- Name: idx_coach_applications_coach; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_coach_applications_coach ON public.coach_applications USING btree (coach_profile_id);


--
-- Name: idx_coach_applications_position; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_coach_applications_position ON public.coach_applications USING btree (gym_position_id);


--
-- Name: idx_coach_certifications_coach_kind_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_coach_certifications_coach_kind_status ON public.coach_certifications USING btree (coach_profile_id, kind, status);


--
-- Name: idx_coach_certs_coach; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_coach_certs_coach ON public.coach_certifications USING btree (coach_profile_id);


--
-- Name: idx_coach_inquiries_client_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_coach_inquiries_client_profile_id ON public.coach_inquiries USING btree (client_profile_id);


--
-- Name: idx_coach_inquiries_coach_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_coach_inquiries_coach_profile_id ON public.coach_inquiries USING btree (coach_profile_id);


--
-- Name: idx_coach_packages_coach_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_coach_packages_coach_profile_id ON public.coach_packages USING btree (coach_profile_id);


--
-- Name: idx_coach_portfolio_photos_coach_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_coach_portfolio_photos_coach_profile_id ON public.coach_portfolio_photos USING btree (coach_profile_id);


--
-- Name: idx_coach_profiles_approval_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_coach_profiles_approval_status ON public.coach_profiles USING btree (approval_status);


--
-- Name: idx_coach_profiles_city; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_coach_profiles_city ON public.coach_profiles USING btree (city);


--
-- Name: idx_coach_profiles_gym; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_coach_profiles_gym ON public.coach_profiles USING btree (affiliated_gym_id);


--
-- Name: idx_coach_ratings_client_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_coach_ratings_client_profile_id ON public.coach_ratings USING btree (client_profile_id);


--
-- Name: idx_coach_ratings_coach_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_coach_ratings_coach_profile_id ON public.coach_ratings USING btree (coach_profile_id);


--
-- Name: idx_coach_session_pricing_session_type_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_coach_session_pricing_session_type_id ON public.coach_session_pricing USING btree (session_type_id);


--
-- Name: idx_coach_specialties_specialty_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_coach_specialties_specialty_id ON public.coach_specialties USING btree (specialty_id);


--
-- Name: idx_coach_training_history_coach; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_coach_training_history_coach ON public.coach_training_history USING btree (coach_profile_id);


--
-- Name: idx_coach_training_history_gym_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_coach_training_history_gym_id ON public.coach_training_history USING btree (gym_id);


--
-- Name: idx_diet_food_items_plan; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_diet_food_items_plan ON public.diet_food_items USING btree (diet_plan_id, order_index);


--
-- Name: idx_diet_plan_requests_client_package_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_diet_plan_requests_client_package_id ON public.diet_plan_requests USING btree (client_package_id);


--
-- Name: idx_diet_plan_requests_coach_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_diet_plan_requests_coach_status ON public.diet_plan_requests USING btree (coach_profile_id, status, plan_date);


--
-- Name: idx_diet_plans_client_package_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_diet_plans_client_package_id ON public.diet_plans USING btree (client_package_id);


--
-- Name: idx_diet_plans_coach_date; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_diet_plans_coach_date ON public.diet_plans USING btree (coach_profile_id, plan_date DESC) WHERE (coach_profile_id IS NOT NULL);


--
-- Name: idx_diet_template_items_template; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_diet_template_items_template ON public.diet_template_items USING btree (diet_template_id, order_index);


--
-- Name: idx_diet_templates_coach; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_diet_templates_coach ON public.diet_templates USING btree (coach_profile_id, created_at DESC);


--
-- Name: idx_disputes_booking; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_disputes_booking ON public.disputes USING btree (booking_id);


--
-- Name: idx_disputes_class_registration_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_disputes_class_registration_id ON public.disputes USING btree (class_registration_id);


--
-- Name: idx_disputes_raised_by_user_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_disputes_raised_by_user_id ON public.disputes USING btree (raised_by_user_id);


--
-- Name: idx_disputes_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_disputes_status ON public.disputes USING btree (status);


--
-- Name: idx_exercises_plan; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_exercises_plan ON public.exercises USING btree (workout_plan_id, order_index);


--
-- Name: idx_files_owner_user_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_files_owner_user_id ON public.files USING btree (owner_user_id);


--
-- Name: idx_files_uploaded_by_user_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_files_uploaded_by_user_id ON public.files USING btree (uploaded_by_user_id);


--
-- Name: idx_fitness_connections_expiry; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_fitness_connections_expiry ON public.fitness_connections USING btree (token_expires_at) WHERE (needs_reauth = false);


--
-- Name: idx_fitness_connections_provider_user; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_fitness_connections_provider_user ON public.fitness_connections USING btree (provider, provider_user_id);


--
-- Name: idx_ft_booking; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_ft_booking ON public.financial_transactions USING btree (booking_id);


--
-- Name: idx_ft_class_registration; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_ft_class_registration ON public.financial_transactions USING btree (class_registration_id);


--
-- Name: idx_ft_client; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_ft_client ON public.financial_transactions USING btree (client_profile_id);


--
-- Name: idx_ft_client_membership; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_ft_client_membership ON public.financial_transactions USING btree (client_membership_id);


--
-- Name: idx_ft_client_package; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_ft_client_package ON public.financial_transactions USING btree (client_package_id);


--
-- Name: idx_ft_coach; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_ft_coach ON public.financial_transactions USING btree (coach_profile_id);


--
-- Name: idx_ft_created; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_ft_created ON public.financial_transactions USING btree (created_at DESC);


--
-- Name: idx_ft_gym; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_ft_gym ON public.financial_transactions USING btree (gym_id);


--
-- Name: idx_ft_initiated_by; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_ft_initiated_by ON public.financial_transactions USING btree (initiated_by_user_id);


--
-- Name: idx_ft_payment; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_ft_payment ON public.financial_transactions USING btree (payment_id);


--
-- Name: idx_ft_token_purchase; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_ft_token_purchase ON public.financial_transactions USING btree (token_purchase_id);


--
-- Name: idx_grocery_items_list; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_grocery_items_list ON public.grocery_items USING btree (grocery_list_id, order_index);


--
-- Name: idx_grocery_list_requests_client_package_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_grocery_list_requests_client_package_id ON public.grocery_list_requests USING btree (client_package_id);


--
-- Name: idx_grocery_list_requests_coach_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_grocery_list_requests_coach_status ON public.grocery_list_requests USING btree (coach_profile_id, status, list_date);


--
-- Name: idx_grocery_lists_client_package_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_grocery_lists_client_package_id ON public.grocery_lists USING btree (client_package_id);


--
-- Name: idx_grocery_lists_coach_date; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_grocery_lists_coach_date ON public.grocery_lists USING btree (coach_profile_id, list_date DESC) WHERE (coach_profile_id IS NOT NULL);


--
-- Name: idx_grocery_template_items_template; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_grocery_template_items_template ON public.grocery_template_items USING btree (grocery_template_id, order_index);


--
-- Name: idx_grocery_templates_coach; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_grocery_templates_coach ON public.grocery_templates USING btree (coach_profile_id, created_at DESC);


--
-- Name: idx_gym_area_links_to_area_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_gym_area_links_to_area_id ON public.gym_area_links USING btree (to_area_id);


--
-- Name: idx_gym_areas_gym_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_gym_areas_gym_id ON public.gym_areas USING btree (gym_id);


--
-- Name: idx_gym_invitations_coach_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_gym_invitations_coach_profile_id ON public.gym_invitations USING btree (coach_profile_id);


--
-- Name: idx_gym_invitations_position_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_gym_invitations_position_id ON public.gym_invitations USING btree (position_id);


--
-- Name: idx_gym_positions_gym; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_gym_positions_gym ON public.gym_positions USING btree (gym_id);


--
-- Name: idx_gym_positions_specialty_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_gym_positions_specialty_id ON public.gym_positions USING btree (specialty_id);


--
-- Name: idx_gym_positions_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_gym_positions_status ON public.gym_positions USING btree (status);


--
-- Name: idx_gym_ratings_client_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_gym_ratings_client_profile_id ON public.gym_ratings USING btree (client_profile_id);


--
-- Name: idx_gym_ratings_gym_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_gym_ratings_gym_id ON public.gym_ratings USING btree (gym_id);


--
-- Name: idx_gym_session_pricing_session_type_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_gym_session_pricing_session_type_id ON public.gym_session_pricing USING btree (session_type_id);


--
-- Name: idx_gym_tours_start_area_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_gym_tours_start_area_id ON public.gym_tours USING btree (start_area_id);


--
-- Name: idx_gyms_approval_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_gyms_approval_status ON public.gyms USING btree (approval_status);


--
-- Name: idx_gyms_city; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_gyms_city ON public.gyms USING btree (city);


--
-- Name: idx_gyms_manager; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_gyms_manager ON public.gyms USING btree (manager_user_id);


--
-- Name: idx_health_metric_annotations_coach_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_health_metric_annotations_coach_profile_id ON public.health_metric_annotations USING btree (coach_profile_id);


--
-- Name: idx_health_metric_annotations_health_metric_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_health_metric_annotations_health_metric_id ON public.health_metric_annotations USING btree (health_metric_id);


--
-- Name: idx_health_metrics_client_recorded; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_health_metrics_client_recorded ON public.health_metrics USING btree (client_profile_id, recorded_at);


--
-- Name: idx_health_notes_client; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_health_notes_client ON public.health_notes USING btree (client_profile_id);


--
-- Name: idx_health_notes_type; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_health_notes_type ON public.health_notes USING btree (note_type);


--
-- Name: idx_idempotency_created_at; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_idempotency_created_at ON public.idempotency_keys USING btree (created_at);


--
-- Name: idx_logged_exercises_workout_log_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_logged_exercises_workout_log_id ON public.logged_exercises USING btree (workout_log_id);


--
-- Name: idx_loyalty_perk_redemptions_client_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_loyalty_perk_redemptions_client_profile_id ON public.loyalty_perk_redemptions USING btree (client_profile_id);


--
-- Name: idx_loyalty_perk_redemptions_loyalty_perk_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_loyalty_perk_redemptions_loyalty_perk_id ON public.loyalty_perk_redemptions USING btree (loyalty_perk_id);


--
-- Name: idx_loyalty_perks_coach_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_loyalty_perks_coach_profile_id ON public.loyalty_perks USING btree (coach_profile_id);


--
-- Name: idx_loyalty_perks_gym_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_loyalty_perks_gym_id ON public.loyalty_perks USING btree (gym_id);


--
-- Name: idx_membership_tiers_coach_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_membership_tiers_coach_profile_id ON public.membership_tiers USING btree (coach_profile_id);


--
-- Name: idx_membership_tiers_gym_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_membership_tiers_gym_id ON public.membership_tiers USING btree (gym_id);


--
-- Name: idx_notifications_user_created; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_notifications_user_created ON public.notifications USING btree (user_id, created_at);


--
-- Name: idx_notifications_user_ref_unread; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_notifications_user_ref_unread ON public.notifications USING btree (user_id, ref_type, ref_id) WHERE (is_read = false);


--
-- Name: idx_oauth_states_expires; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_oauth_states_expires ON public.oauth_states USING btree (expires_at) WHERE (used_at IS NULL);


--
-- Name: idx_oauth_states_user_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_oauth_states_user_id ON public.oauth_states USING btree (user_id);


--
-- Name: idx_package_cancellation_decisions_client_package_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_package_cancellation_decisions_client_package_id ON public.package_cancellation_decisions USING btree (client_package_id);


--
-- Name: idx_package_cancellation_decisions_coach_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_package_cancellation_decisions_coach_profile_id ON public.package_cancellation_decisions USING btree (coach_profile_id);


--
-- Name: idx_package_ratings_client_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_package_ratings_client_profile_id ON public.package_ratings USING btree (client_profile_id);


--
-- Name: idx_package_ratings_coach_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_package_ratings_coach_profile_id ON public.package_ratings USING btree (coach_profile_id);


--
-- Name: idx_package_visits_client_package; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_package_visits_client_package ON public.package_visits USING btree (client_package_id);


--
-- Name: idx_package_visits_coach_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_package_visits_coach_status ON public.package_visits USING btree (coach_profile_id, status);


--
-- Name: idx_package_visits_completed_by; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_package_visits_completed_by ON public.package_visits USING btree (completed_by_user_id);


--
-- Name: idx_package_visits_scanned_by; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_package_visits_scanned_by ON public.package_visits USING btree (scanned_by_user_id);


--
-- Name: idx_payments_client; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_payments_client ON public.payments USING btree (client_profile_id);


--
-- Name: idx_payments_coach_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_payments_coach_profile_id ON public.payments USING btree (coach_profile_id);


--
-- Name: idx_payments_gym_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_payments_gym_id ON public.payments USING btree (gym_id);


--
-- Name: idx_payments_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_payments_status ON public.payments USING btree (status);


--
-- Name: idx_pe_action; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_pe_action ON public.payout_events USING btree (action);


--
-- Name: idx_pe_created; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_pe_created ON public.payout_events USING btree (created_at DESC);


--
-- Name: idx_pe_membership; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_pe_membership ON public.payout_events USING btree (client_membership_id);


--
-- Name: idx_pe_payment; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_pe_payment ON public.payout_events USING btree (payment_id);


--
-- Name: idx_penalty_appeals_penalty_charge_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_penalty_appeals_penalty_charge_id ON public.penalty_appeals USING btree (penalty_charge_id);


--
-- Name: idx_penalty_appeals_submitted_by_user_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_penalty_appeals_submitted_by_user_id ON public.penalty_appeals USING btree (submitted_by_user_id);


--
-- Name: idx_penalty_charges_booking_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_penalty_charges_booking_id ON public.penalty_charges USING btree (booking_id);


--
-- Name: idx_penalty_charges_class_registration_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_penalty_charges_class_registration_id ON public.penalty_charges USING btree (class_registration_id);


--
-- Name: idx_penalty_charges_class_schedule_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_penalty_charges_class_schedule_id ON public.penalty_charges USING btree (class_schedule_id);


--
-- Name: idx_penalty_charges_client_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_penalty_charges_client_profile_id ON public.penalty_charges USING btree (client_profile_id);


--
-- Name: idx_penalty_charges_coach_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_penalty_charges_coach_profile_id ON public.penalty_charges USING btree (coach_profile_id);


--
-- Name: idx_penalty_charges_gym_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_penalty_charges_gym_id ON public.penalty_charges USING btree (gym_id);


--
-- Name: idx_pkg_conv_client_last; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_pkg_conv_client_last ON public.package_conversations USING btree (client_profile_id, last_message_at DESC);


--
-- Name: idx_pkg_conv_coach_last; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_pkg_conv_coach_last ON public.package_conversations USING btree (coach_profile_id, last_message_at DESC);


--
-- Name: idx_pkg_msg_conversation_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_pkg_msg_conversation_id ON public.package_messages USING btree (conversation_id, id DESC);


--
-- Name: idx_pkg_msg_sender_user; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_pkg_msg_sender_user ON public.package_messages USING btree (sender_user_id);


--
-- Name: idx_promo_code_clients_client; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_promo_code_clients_client ON public.promo_code_clients USING btree (client_profile_id);


--
-- Name: idx_promo_code_redemptions_client_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_promo_code_redemptions_client_profile_id ON public.promo_code_redemptions USING btree (client_profile_id);


--
-- Name: idx_promo_codes_coach_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_promo_codes_coach_profile_id ON public.promo_codes USING btree (coach_profile_id);


--
-- Name: idx_promo_codes_gym_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_promo_codes_gym_id ON public.promo_codes USING btree (gym_id);


--
-- Name: idx_promo_codes_owner_client_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_promo_codes_owner_client_profile_id ON public.promo_codes USING btree (owner_client_profile_id);


--
-- Name: idx_promo_redemptions_code; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_promo_redemptions_code ON public.promo_code_redemptions USING btree (promo_code_id);


--
-- Name: idx_promo_redemptions_code_client; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_promo_redemptions_code_client ON public.promo_code_redemptions USING btree (promo_code_id, client_profile_id);


--
-- Name: idx_promo_redemptions_context; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_promo_redemptions_context ON public.promo_code_redemptions USING btree (context_type, context_id);


--
-- Name: idx_provider_events_received_at; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_provider_events_received_at ON public.provider_events USING btree (received_at);


--
-- Name: idx_prt_token; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_prt_token ON public.password_reset_tokens USING btree (token);


--
-- Name: idx_prt_user; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_prt_user ON public.password_reset_tokens USING btree (user_id);


--
-- Name: idx_qr_credentials_auth_session_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_qr_credentials_auth_session_id ON public.qr_credentials USING btree (auth_session_id);


--
-- Name: idx_qr_credentials_authorized_scanner_user_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_qr_credentials_authorized_scanner_user_id ON public.qr_credentials USING btree (authorized_scanner_user_id);


--
-- Name: idx_qr_credentials_rotated_from_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_qr_credentials_rotated_from_id ON public.qr_credentials USING btree (rotated_from_id);


--
-- Name: idx_qr_credentials_used_by_user_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_qr_credentials_used_by_user_id ON public.qr_credentials USING btree (used_by_user_id);


--
-- Name: idx_qr_scan_credential; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_qr_scan_credential ON public.qr_scan_events USING btree (qr_credential_id, scanned_at DESC);


--
-- Name: idx_qr_scan_events_scanner_user_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_qr_scan_events_scanner_user_id ON public.qr_scan_events USING btree (scanner_user_id);


--
-- Name: idx_qr_scan_suspicious; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_qr_scan_suspicious ON public.qr_scan_events USING btree (scanned_at DESC) WHERE suspicious;


--
-- Name: idx_qr_scan_time; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_qr_scan_time ON public.qr_scan_events USING btree (scanned_at DESC);


--
-- Name: idx_qr_status_expires; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_qr_status_expires ON public.qr_credentials USING btree (status, expires_at);


--
-- Name: idx_qr_subject; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_qr_subject ON public.qr_credentials USING btree (subject_user_id);


--
-- Name: idx_reschedule_requests_booking_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_reschedule_requests_booking_id ON public.reschedule_requests USING btree (booking_id);


--
-- Name: idx_reschedule_requests_proposed_slot_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_reschedule_requests_proposed_slot_id ON public.reschedule_requests USING btree (proposed_slot_id);


--
-- Name: idx_session_notes_client_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_session_notes_client_profile_id ON public.session_notes USING btree (client_profile_id);


--
-- Name: idx_session_notes_coach_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_session_notes_coach_profile_id ON public.session_notes USING btree (coach_profile_id);


--
-- Name: idx_template_exercises_template; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_template_exercises_template ON public.template_exercises USING btree (workout_template_id, order_index);


--
-- Name: idx_tlm_lot; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_tlm_lot ON public.token_lot_movements USING btree (lot_id);


--
-- Name: idx_tlm_transaction; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_tlm_transaction ON public.token_lot_movements USING btree (transaction_id);


--
-- Name: idx_token_lots_client; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_token_lots_client ON public.token_lots USING btree (client_profile_id, id);


--
-- Name: idx_token_purchases_client; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_token_purchases_client ON public.token_purchases USING btree (client_profile_id, created_at DESC);


--
-- Name: idx_token_purchases_package; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_token_purchases_package ON public.token_purchases USING btree (token_package_id);


--
-- Name: idx_tt_client; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_tt_client ON public.token_transactions USING btree (client_profile_id, id DESC);


--
-- Name: idx_tt_created_by; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_tt_created_by ON public.token_transactions USING btree (created_by);


--
-- Name: idx_tt_membership; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_tt_membership ON public.token_transactions USING btree (client_membership_id);


--
-- Name: idx_tt_payment; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_tt_payment ON public.token_transactions USING btree (payment_id);


--
-- Name: idx_tt_reference; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_tt_reference ON public.token_transactions USING btree (reference_type, reference_id);


--
-- Name: idx_users_role; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_users_role ON public.users USING btree (role);


--
-- Name: idx_waitlist_entries_availability_slot_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_waitlist_entries_availability_slot_id ON public.waitlist_entries USING btree (availability_slot_id);


--
-- Name: idx_waitlist_entries_class_schedule_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_waitlist_entries_class_schedule_id ON public.waitlist_entries USING btree (class_schedule_id);


--
-- Name: idx_waitlist_entries_client_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_waitlist_entries_client_profile_id ON public.waitlist_entries USING btree (client_profile_id);


--
-- Name: idx_workout_logs_client_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workout_logs_client_profile_id ON public.workout_logs USING btree (client_profile_id);


--
-- Name: idx_workout_plan_requests_client; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workout_plan_requests_client ON public.workout_plan_requests USING btree (client_profile_id, status);


--
-- Name: idx_workout_plan_requests_coach_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workout_plan_requests_coach_status ON public.workout_plan_requests USING btree (coach_profile_id, status);


--
-- Name: idx_workout_plans_client_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workout_plans_client_profile_id ON public.workout_plans USING btree (client_profile_id);


--
-- Name: idx_workout_plans_coach; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workout_plans_coach ON public.workout_plans USING btree (coach_profile_id);


--
-- Name: idx_workout_templates_coach; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workout_templates_coach ON public.workout_templates USING btree (coach_profile_id);


--
-- Name: ix_class_schedules_awaiting_coach; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_class_schedules_awaiting_coach ON public.class_schedules USING btree (class_date, start_time) WHERE (needs_new_coach AND is_active);


--
-- Name: uq_appeals_one_pending_per_user; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_appeals_one_pending_per_user ON public.appeals USING btree (user_id) WHERE ((status)::text = 'PENDING'::text);


--
-- Name: uq_banners_image_file_id; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_banners_image_file_id ON public.banners USING btree (image_file_id);


--
-- Name: uq_bookings_slot_client; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_bookings_slot_client ON public.bookings USING btree (availability_slot_id, client_profile_id) WHERE ((status)::text <> 'CANCELLED'::text);


--
-- Name: uq_class_registrations_schedule_client_live; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_class_registrations_schedule_client_live ON public.class_registrations USING btree (class_schedule_id, client_profile_id) WHERE ((status)::text <> 'CANCELLED'::text);


--
-- Name: uq_coach_certifications_document_file_id; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_coach_certifications_document_file_id ON public.coach_certifications USING btree (document_file_id);


--
-- Name: uq_coach_portfolio_photos_image_file_id; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_coach_portfolio_photos_image_file_id ON public.coach_portfolio_photos USING btree (image_file_id);


--
-- Name: uq_coach_profiles_photo_file_id; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_coach_profiles_photo_file_id ON public.coach_profiles USING btree (photo_file_id);


--
-- Name: uq_diet_plan_requests_client_date; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_diet_plan_requests_client_date ON public.diet_plan_requests USING btree (client_profile_id, plan_date) WHERE ((status)::text <> 'DECLINED'::text);


--
-- Name: uq_diet_plans_client_date; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_diet_plans_client_date ON public.diet_plans USING btree (client_profile_id, plan_date);


--
-- Name: uq_disputes_client_membership; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_disputes_client_membership ON public.disputes USING btree (client_membership_id) WHERE (client_membership_id IS NOT NULL);


--
-- Name: uq_disputes_client_package; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_disputes_client_package ON public.disputes USING btree (client_package_id) WHERE (client_package_id IS NOT NULL);


--
-- Name: uq_fitness_connections_user_provider; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_fitness_connections_user_provider ON public.fitness_connections USING btree (user_id, provider);


--
-- Name: uq_ft_membership_once; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_ft_membership_once ON public.financial_transactions USING btree (client_membership_id, type) WHERE (((type)::text = ANY ((ARRAY['GYM_PAYOUT'::character varying, 'CLIENT_PAYMENT'::character varying])::text[])) AND (client_membership_id IS NOT NULL));


--
-- Name: uq_ft_payment_payout; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_ft_payment_payout ON public.financial_transactions USING btree (payment_id, type) WHERE (((type)::text = ANY ((ARRAY['COACH_PAYOUT'::character varying, 'GYM_PAYOUT'::character varying, 'CLIENT_PAYMENT'::character varying])::text[])) AND (payment_id IS NOT NULL));


--
-- Name: uq_ft_token_purchase_once; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_ft_token_purchase_once ON public.financial_transactions USING btree (token_purchase_id) WHERE ((type)::text = 'TOKEN_PURCHASE'::text);


--
-- Name: uq_grocery_list_requests_client_date; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_grocery_list_requests_client_date ON public.grocery_list_requests USING btree (client_profile_id, list_date) WHERE ((status)::text <> 'DECLINED'::text);


--
-- Name: uq_grocery_lists_client_date; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_grocery_lists_client_date ON public.grocery_lists USING btree (client_profile_id, list_date);


--
-- Name: uq_gym_areas_panorama_file_id; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_gym_areas_panorama_file_id ON public.gym_areas USING btree (panorama_file_id);


--
-- Name: uq_gym_areas_thumbnail_file_id; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_gym_areas_thumbnail_file_id ON public.gym_areas USING btree (thumbnail_file_id);


--
-- Name: uq_gym_invitation; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_gym_invitation ON public.gym_invitations USING btree (gym_id, coach_profile_id, position_id) WHERE ((status)::text <> 'WITHDRAWN'::text);


--
-- Name: uq_gym_ratings_membership; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_gym_ratings_membership ON public.gym_ratings USING btree (client_membership_id) WHERE (client_membership_id IS NOT NULL);


--
-- Name: uq_gyms_cover_file_id; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_gyms_cover_file_id ON public.gyms USING btree (cover_file_id);


--
-- Name: uq_gyms_registration_number; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_gyms_registration_number ON public.gyms USING btree (registration_number);


--
-- Name: uq_health_metrics_per_day; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_health_metrics_per_day ON public.health_metrics USING btree (client_profile_id, ((recorded_at)::date));


--
-- Name: uq_health_notes_pdf_file_id; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_health_notes_pdf_file_id ON public.health_notes USING btree (pdf_file_id);


--
-- Name: uq_hero_slides_image_file_id; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_hero_slides_image_file_id ON public.hero_slides USING btree (image_file_id);


--
-- Name: uq_idempotency_key_user; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_idempotency_key_user ON public.idempotency_keys USING btree (user_id, idempotency_key);


--
-- Name: uq_oauth_accounts_provider_user; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_oauth_accounts_provider_user ON public.oauth_accounts USING btree (provider, provider_user_id);


--
-- Name: uq_oauth_accounts_user_provider; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_oauth_accounts_user_provider ON public.oauth_accounts USING btree (user_id, provider);


--
-- Name: uq_oauth_states_hash; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_oauth_states_hash ON public.oauth_states USING btree (state_hash);


--
-- Name: uq_payments_class_registration_id; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_payments_class_registration_id ON public.payments USING btree (class_registration_id) WHERE (class_registration_id IS NOT NULL);


--
-- Name: uq_payments_client_package_id; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_payments_client_package_id ON public.payments USING btree (client_package_id) WHERE (client_package_id IS NOT NULL);


--
-- Name: uq_penalty_appeals_evidence_file_id; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_penalty_appeals_evidence_file_id ON public.penalty_appeals USING btree (evidence_file_id);


--
-- Name: uq_provider_events_provider_event; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_provider_events_provider_event ON public.provider_events USING btree (provider, event_id);


--
-- Name: uq_qr_active_booking; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_qr_active_booking ON public.qr_credentials USING btree (booking_id) WHERE (((status)::text = 'ACTIVE'::text) AND (booking_id IS NOT NULL));


--
-- Name: uq_qr_active_class; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_qr_active_class ON public.qr_credentials USING btree (class_registration_id) WHERE (((status)::text = 'ACTIVE'::text) AND (class_registration_id IS NOT NULL));


--
-- Name: uq_qr_active_membership; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_qr_active_membership ON public.qr_credentials USING btree (client_membership_id) WHERE (((status)::text = 'ACTIVE'::text) AND (client_membership_id IS NOT NULL));


--
-- Name: uq_qr_active_package; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_qr_active_package ON public.qr_credentials USING btree (client_package_id) WHERE (((status)::text = 'ACTIVE'::text) AND (client_package_id IS NOT NULL));


--
-- Name: uq_token_lots_purchase; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_token_lots_purchase ON public.token_lots USING btree (token_purchase_id) WHERE (token_purchase_id IS NOT NULL);


--
-- Name: uq_token_purchases_provider_ref; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_token_purchases_provider_ref ON public.token_purchases USING btree (provider, provider_reference) WHERE (provider_reference IS NOT NULL);


--
-- Name: uq_tt_payment_once; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_tt_payment_once ON public.token_transactions USING btree (reference_type, reference_id) WHERE ((type)::text = 'PAYMENT'::text);


--
-- Name: uq_tt_purchase_once; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_tt_purchase_once ON public.token_transactions USING btree (token_purchase_id) WHERE ((type)::text = 'PURCHASE'::text);


--
-- Name: uq_users_email_lower; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_users_email_lower ON public.users USING btree (lower((email)::text));


--
-- Name: uq_users_phone; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_users_phone ON public.users USING btree (phone_number) WHERE (phone_number IS NOT NULL);


--
-- Name: uq_workout_plan_requests_booking; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_workout_plan_requests_booking ON public.workout_plan_requests USING btree (booking_id);


--
-- Name: payout_events trg_payout_events_append_only; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_payout_events_append_only BEFORE DELETE OR UPDATE ON public.payout_events FOR EACH ROW EXECUTE FUNCTION public.payout_events_append_only();


--
-- Name: token_lot_movements trg_token_lot_movements_append_only; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_token_lot_movements_append_only BEFORE DELETE OR UPDATE ON public.token_lot_movements FOR EACH ROW EXECUTE FUNCTION public.token_ledger_append_only();


--
-- Name: token_transactions trg_token_transactions_append_only; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_token_transactions_append_only BEFORE DELETE OR UPDATE ON public.token_transactions FOR EACH ROW EXECUTE FUNCTION public.token_ledger_append_only();


--
-- Name: appeals appeals_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.appeals
    ADD CONSTRAINT appeals_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id);


--
-- Name: auth_sessions auth_sessions_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.auth_sessions
    ADD CONSTRAINT auth_sessions_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: banners banners_image_file_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.banners
    ADD CONSTRAINT banners_image_file_id_fkey FOREIGN KEY (image_file_id) REFERENCES public.files(id);


--
-- Name: booking_status_changes booking_status_changes_actor_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.booking_status_changes
    ADD CONSTRAINT booking_status_changes_actor_user_id_fkey FOREIGN KEY (actor_user_id) REFERENCES public.users(id);


--
-- Name: booking_status_changes booking_status_changes_booking_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.booking_status_changes
    ADD CONSTRAINT booking_status_changes_booking_id_fkey FOREIGN KEY (booking_id) REFERENCES public.bookings(id);


--
-- Name: booking_status_changes booking_status_changes_class_registration_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.booking_status_changes
    ADD CONSTRAINT booking_status_changes_class_registration_id_fkey FOREIGN KEY (class_registration_id) REFERENCES public.class_registrations(id);


--
-- Name: bookings bookings_client_membership_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bookings
    ADD CONSTRAINT bookings_client_membership_id_fkey FOREIGN KEY (client_membership_id) REFERENCES public.client_memberships(id);


--
-- Name: bookings bookings_client_package_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bookings
    ADD CONSTRAINT bookings_client_package_id_fkey FOREIGN KEY (client_package_id) REFERENCES public.client_packages(id);


--
-- Name: bookings bookings_session_type_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bookings
    ADD CONSTRAINT bookings_session_type_id_fkey FOREIGN KEY (session_type_id) REFERENCES public.session_types(id) ON DELETE SET NULL;


--
-- Name: class_issue_reports class_issue_reports_class_schedule_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.class_issue_reports
    ADD CONSTRAINT class_issue_reports_class_schedule_id_fkey FOREIGN KEY (class_schedule_id) REFERENCES public.class_schedules(id) ON DELETE CASCADE;


--
-- Name: class_issue_reports class_issue_reports_gym_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.class_issue_reports
    ADD CONSTRAINT class_issue_reports_gym_id_fkey FOREIGN KEY (gym_id) REFERENCES public.gyms(id) ON DELETE CASCADE;


--
-- Name: class_schedules class_schedules_session_type_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.class_schedules
    ADD CONSTRAINT class_schedules_session_type_id_fkey FOREIGN KEY (session_type_id) REFERENCES public.session_types(id) ON DELETE SET NULL;


--
-- Name: client_fitness_goals client_fitness_goals_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_fitness_goals
    ADD CONSTRAINT client_fitness_goals_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: client_fitness_goals client_fitness_goals_specialty_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_fitness_goals
    ADD CONSTRAINT client_fitness_goals_specialty_id_fkey FOREIGN KEY (specialty_id) REFERENCES public.specialties(id);


--
-- Name: client_memberships client_memberships_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_memberships
    ADD CONSTRAINT client_memberships_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: client_memberships client_memberships_gym_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_memberships
    ADD CONSTRAINT client_memberships_gym_id_fkey FOREIGN KEY (gym_id) REFERENCES public.gyms(id);


--
-- Name: client_memberships client_memberships_membership_tier_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_memberships
    ADD CONSTRAINT client_memberships_membership_tier_id_fkey FOREIGN KEY (membership_tier_id) REFERENCES public.membership_tiers(id);


--
-- Name: client_packages client_packages_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_packages
    ADD CONSTRAINT client_packages_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: client_packages client_packages_coach_package_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_packages
    ADD CONSTRAINT client_packages_coach_package_id_fkey FOREIGN KEY (coach_package_id) REFERENCES public.coach_packages(id);


--
-- Name: client_packages client_packages_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_packages
    ADD CONSTRAINT client_packages_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: client_previous_trainers client_previous_trainers_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_previous_trainers
    ADD CONSTRAINT client_previous_trainers_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: client_previous_trainers client_previous_trainers_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_previous_trainers
    ADD CONSTRAINT client_previous_trainers_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: client_training_gyms client_training_gyms_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_training_gyms
    ADD CONSTRAINT client_training_gyms_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: client_training_gyms client_training_gyms_gym_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_training_gyms
    ADD CONSTRAINT client_training_gyms_gym_id_fkey FOREIGN KEY (gym_id) REFERENCES public.gyms(id);


--
-- Name: coach_certifications coach_certifications_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_certifications
    ADD CONSTRAINT coach_certifications_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id) ON DELETE CASCADE;


--
-- Name: coach_certifications coach_certifications_document_file_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_certifications
    ADD CONSTRAINT coach_certifications_document_file_id_fkey FOREIGN KEY (document_file_id) REFERENCES public.files(id);


--
-- Name: coach_inquiries coach_inquiries_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_inquiries
    ADD CONSTRAINT coach_inquiries_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: coach_inquiries coach_inquiries_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_inquiries
    ADD CONSTRAINT coach_inquiries_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: coach_packages coach_packages_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_packages
    ADD CONSTRAINT coach_packages_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: coach_portfolio_photos coach_portfolio_photos_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_portfolio_photos
    ADD CONSTRAINT coach_portfolio_photos_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: coach_portfolio_photos coach_portfolio_photos_image_file_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_portfolio_photos
    ADD CONSTRAINT coach_portfolio_photos_image_file_id_fkey FOREIGN KEY (image_file_id) REFERENCES public.files(id);


--
-- Name: coach_profiles coach_profiles_photo_file_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_profiles
    ADD CONSTRAINT coach_profiles_photo_file_id_fkey FOREIGN KEY (photo_file_id) REFERENCES public.files(id);


--
-- Name: coach_ratings coach_ratings_booking_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_ratings
    ADD CONSTRAINT coach_ratings_booking_id_fkey FOREIGN KEY (booking_id) REFERENCES public.bookings(id);


--
-- Name: coach_ratings coach_ratings_class_registration_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_ratings
    ADD CONSTRAINT coach_ratings_class_registration_id_fkey FOREIGN KEY (class_registration_id) REFERENCES public.class_registrations(id);


--
-- Name: coach_ratings coach_ratings_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_ratings
    ADD CONSTRAINT coach_ratings_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: coach_ratings coach_ratings_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_ratings
    ADD CONSTRAINT coach_ratings_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: coach_training_history coach_training_history_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_training_history
    ADD CONSTRAINT coach_training_history_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id) ON DELETE CASCADE;


--
-- Name: coach_training_history coach_training_history_gym_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_training_history
    ADD CONSTRAINT coach_training_history_gym_id_fkey FOREIGN KEY (gym_id) REFERENCES public.gyms(id);


--
-- Name: diet_food_items diet_food_items_diet_plan_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.diet_food_items
    ADD CONSTRAINT diet_food_items_diet_plan_id_fkey FOREIGN KEY (diet_plan_id) REFERENCES public.diet_plans(id) ON DELETE CASCADE;


--
-- Name: diet_plan_requests diet_plan_requests_client_package_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.diet_plan_requests
    ADD CONSTRAINT diet_plan_requests_client_package_id_fkey FOREIGN KEY (client_package_id) REFERENCES public.client_packages(id);


--
-- Name: diet_plan_requests diet_plan_requests_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.diet_plan_requests
    ADD CONSTRAINT diet_plan_requests_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: diet_plan_requests diet_plan_requests_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.diet_plan_requests
    ADD CONSTRAINT diet_plan_requests_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: diet_plans diet_plans_client_package_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.diet_plans
    ADD CONSTRAINT diet_plans_client_package_id_fkey FOREIGN KEY (client_package_id) REFERENCES public.client_packages(id);


--
-- Name: diet_plans diet_plans_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.diet_plans
    ADD CONSTRAINT diet_plans_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: diet_plans diet_plans_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.diet_plans
    ADD CONSTRAINT diet_plans_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: diet_template_items diet_template_items_diet_template_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.diet_template_items
    ADD CONSTRAINT diet_template_items_diet_template_id_fkey FOREIGN KEY (diet_template_id) REFERENCES public.diet_templates(id) ON DELETE CASCADE;


--
-- Name: diet_templates diet_templates_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.diet_templates
    ADD CONSTRAINT diet_templates_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id) ON DELETE CASCADE;


--
-- Name: disputes disputes_class_registration_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.disputes
    ADD CONSTRAINT disputes_class_registration_id_fkey FOREIGN KEY (class_registration_id) REFERENCES public.class_registrations(id) ON DELETE CASCADE;


--
-- Name: files files_owner_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.files
    ADD CONSTRAINT files_owner_user_id_fkey FOREIGN KEY (owner_user_id) REFERENCES public.users(id) ON DELETE SET NULL;


--
-- Name: files files_uploaded_by_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.files
    ADD CONSTRAINT files_uploaded_by_user_id_fkey FOREIGN KEY (uploaded_by_user_id) REFERENCES public.users(id) ON DELETE SET NULL;


--
-- Name: financial_transactions financial_transactions_booking_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.financial_transactions
    ADD CONSTRAINT financial_transactions_booking_id_fkey FOREIGN KEY (booking_id) REFERENCES public.bookings(id) ON DELETE SET NULL;


--
-- Name: financial_transactions financial_transactions_class_registration_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.financial_transactions
    ADD CONSTRAINT financial_transactions_class_registration_id_fkey FOREIGN KEY (class_registration_id) REFERENCES public.class_registrations(id) ON DELETE SET NULL;


--
-- Name: financial_transactions financial_transactions_client_membership_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.financial_transactions
    ADD CONSTRAINT financial_transactions_client_membership_id_fkey FOREIGN KEY (client_membership_id) REFERENCES public.client_memberships(id) ON DELETE SET NULL;


--
-- Name: financial_transactions financial_transactions_client_package_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.financial_transactions
    ADD CONSTRAINT financial_transactions_client_package_id_fkey FOREIGN KEY (client_package_id) REFERENCES public.client_packages(id) ON DELETE SET NULL;


--
-- Name: financial_transactions financial_transactions_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.financial_transactions
    ADD CONSTRAINT financial_transactions_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id) ON DELETE SET NULL;


--
-- Name: financial_transactions financial_transactions_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.financial_transactions
    ADD CONSTRAINT financial_transactions_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id) ON DELETE SET NULL;


--
-- Name: financial_transactions financial_transactions_gym_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.financial_transactions
    ADD CONSTRAINT financial_transactions_gym_id_fkey FOREIGN KEY (gym_id) REFERENCES public.gyms(id) ON DELETE SET NULL;


--
-- Name: financial_transactions financial_transactions_initiated_by_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.financial_transactions
    ADD CONSTRAINT financial_transactions_initiated_by_user_id_fkey FOREIGN KEY (initiated_by_user_id) REFERENCES public.users(id) ON DELETE SET NULL;


--
-- Name: financial_transactions financial_transactions_payment_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.financial_transactions
    ADD CONSTRAINT financial_transactions_payment_id_fkey FOREIGN KEY (payment_id) REFERENCES public.payments(id) ON DELETE SET NULL;


--
-- Name: financial_transactions financial_transactions_token_purchase_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.financial_transactions
    ADD CONSTRAINT financial_transactions_token_purchase_id_fkey FOREIGN KEY (token_purchase_id) REFERENCES public.token_purchases(id);


--
-- Name: fitness_connections fitness_connections_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.fitness_connections
    ADD CONSTRAINT fitness_connections_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: availability_slots fk_availability_slots_coach; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.availability_slots
    ADD CONSTRAINT fk_availability_slots_coach FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id) ON DELETE CASCADE;


--
-- Name: bookings fk_bookings_client; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bookings
    ADD CONSTRAINT fk_bookings_client FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id) ON DELETE RESTRICT;


--
-- Name: bookings fk_bookings_coach; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bookings
    ADD CONSTRAINT fk_bookings_coach FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id) ON DELETE RESTRICT;


--
-- Name: bookings fk_bookings_slot; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bookings
    ADD CONSTRAINT fk_bookings_slot FOREIGN KEY (availability_slot_id) REFERENCES public.availability_slots(id) ON DELETE RESTRICT;


--
-- Name: class_registrations fk_class_registrations_client; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.class_registrations
    ADD CONSTRAINT fk_class_registrations_client FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id) ON DELETE CASCADE;


--
-- Name: class_registrations fk_class_registrations_membership; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.class_registrations
    ADD CONSTRAINT fk_class_registrations_membership FOREIGN KEY (client_membership_id) REFERENCES public.client_memberships(id);


--
-- Name: class_registrations fk_class_registrations_schedule; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.class_registrations
    ADD CONSTRAINT fk_class_registrations_schedule FOREIGN KEY (class_schedule_id) REFERENCES public.class_schedules(id) ON DELETE CASCADE;


--
-- Name: class_schedules fk_class_schedules_coach; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.class_schedules
    ADD CONSTRAINT fk_class_schedules_coach FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id) ON DELETE SET NULL;


--
-- Name: class_schedules fk_class_schedules_gym; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.class_schedules
    ADD CONSTRAINT fk_class_schedules_gym FOREIGN KEY (gym_id) REFERENCES public.gyms(id) ON DELETE CASCADE;


--
-- Name: class_schedules fk_class_schedules_unassigned_suspended_coach; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.class_schedules
    ADD CONSTRAINT fk_class_schedules_unassigned_suspended_coach FOREIGN KEY (unassigned_suspended_coach_id) REFERENCES public.coach_profiles(id) ON DELETE SET NULL;


--
-- Name: client_profiles fk_client_profiles_user; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.client_profiles
    ADD CONSTRAINT fk_client_profiles_user FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: coach_applications fk_coach_applications_coach; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_applications
    ADD CONSTRAINT fk_coach_applications_coach FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id) ON DELETE CASCADE;


--
-- Name: coach_applications fk_coach_applications_position; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_applications
    ADD CONSTRAINT fk_coach_applications_position FOREIGN KEY (gym_position_id) REFERENCES public.gym_positions(id) ON DELETE CASCADE;


--
-- Name: coach_profiles fk_coach_profiles_gym; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_profiles
    ADD CONSTRAINT fk_coach_profiles_gym FOREIGN KEY (affiliated_gym_id) REFERENCES public.gyms(id) ON DELETE SET NULL;


--
-- Name: coach_profiles fk_coach_profiles_user; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_profiles
    ADD CONSTRAINT fk_coach_profiles_user FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: coach_specialties fk_coach_specialties_coach; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_specialties
    ADD CONSTRAINT fk_coach_specialties_coach FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id) ON DELETE CASCADE;


--
-- Name: coach_specialties fk_coach_specialties_specialty; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_specialties
    ADD CONSTRAINT fk_coach_specialties_specialty FOREIGN KEY (specialty_id) REFERENCES public.specialties(id) ON DELETE CASCADE;


--
-- Name: coach_session_pricing fk_csp_coach; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_session_pricing
    ADD CONSTRAINT fk_csp_coach FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id) ON DELETE CASCADE;


--
-- Name: coach_session_pricing fk_csp_session_type; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.coach_session_pricing
    ADD CONSTRAINT fk_csp_session_type FOREIGN KEY (session_type_id) REFERENCES public.session_types(id) ON DELETE CASCADE;


--
-- Name: disputes fk_disputes_booking; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.disputes
    ADD CONSTRAINT fk_disputes_booking FOREIGN KEY (booking_id) REFERENCES public.bookings(id) ON DELETE CASCADE;


--
-- Name: disputes fk_disputes_client_membership; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.disputes
    ADD CONSTRAINT fk_disputes_client_membership FOREIGN KEY (client_membership_id) REFERENCES public.client_memberships(id) ON DELETE CASCADE;


--
-- Name: disputes fk_disputes_client_package; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.disputes
    ADD CONSTRAINT fk_disputes_client_package FOREIGN KEY (client_package_id) REFERENCES public.client_packages(id) ON DELETE CASCADE;


--
-- Name: disputes fk_disputes_raised_by; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.disputes
    ADD CONSTRAINT fk_disputes_raised_by FOREIGN KEY (raised_by_user_id) REFERENCES public.users(id) ON DELETE RESTRICT;


--
-- Name: exercises fk_exercises_plan; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.exercises
    ADD CONSTRAINT fk_exercises_plan FOREIGN KEY (workout_plan_id) REFERENCES public.workout_plans(id) ON DELETE CASCADE;


--
-- Name: gym_invitations fk_gi_coach; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_invitations
    ADD CONSTRAINT fk_gi_coach FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id) ON DELETE CASCADE;


--
-- Name: gym_invitations fk_gi_gym; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_invitations
    ADD CONSTRAINT fk_gi_gym FOREIGN KEY (gym_id) REFERENCES public.gyms(id) ON DELETE CASCADE;


--
-- Name: gym_invitations fk_gi_position; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_invitations
    ADD CONSTRAINT fk_gi_position FOREIGN KEY (position_id) REFERENCES public.gym_positions(id) ON DELETE SET NULL;


--
-- Name: gym_session_pricing fk_gsp_gym; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_session_pricing
    ADD CONSTRAINT fk_gsp_gym FOREIGN KEY (gym_id) REFERENCES public.gyms(id) ON DELETE CASCADE;


--
-- Name: gym_session_pricing fk_gsp_session_type; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_session_pricing
    ADD CONSTRAINT fk_gsp_session_type FOREIGN KEY (session_type_id) REFERENCES public.session_types(id) ON DELETE CASCADE;


--
-- Name: gym_positions fk_gym_positions_gym; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_positions
    ADD CONSTRAINT fk_gym_positions_gym FOREIGN KEY (gym_id) REFERENCES public.gyms(id) ON DELETE CASCADE;


--
-- Name: gym_positions fk_gym_positions_specialty; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_positions
    ADD CONSTRAINT fk_gym_positions_specialty FOREIGN KEY (specialty_id) REFERENCES public.specialties(id) ON DELETE SET NULL;


--
-- Name: gym_ratings fk_gym_ratings_membership; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_ratings
    ADD CONSTRAINT fk_gym_ratings_membership FOREIGN KEY (client_membership_id) REFERENCES public.client_memberships(id);


--
-- Name: gyms fk_gyms_manager; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gyms
    ADD CONSTRAINT fk_gyms_manager FOREIGN KEY (manager_user_id) REFERENCES public.users(id) ON DELETE RESTRICT;


--
-- Name: health_metrics fk_health_metrics_client; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.health_metrics
    ADD CONSTRAINT fk_health_metrics_client FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id) ON DELETE CASCADE;


--
-- Name: health_notes fk_health_notes_client; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.health_notes
    ADD CONSTRAINT fk_health_notes_client FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id) ON DELETE CASCADE;


--
-- Name: payments fk_payments_booking; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT fk_payments_booking FOREIGN KEY (booking_id) REFERENCES public.bookings(id) ON DELETE RESTRICT;


--
-- Name: payments fk_payments_client; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT fk_payments_client FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id) ON DELETE RESTRICT;


--
-- Name: package_conversations fk_pkg_conv_last_message; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_conversations
    ADD CONSTRAINT fk_pkg_conv_last_message FOREIGN KEY (last_message_id) REFERENCES public.package_messages(id);


--
-- Name: template_exercises fk_template_exercises_template; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.template_exercises
    ADD CONSTRAINT fk_template_exercises_template FOREIGN KEY (workout_template_id) REFERENCES public.workout_templates(id) ON DELETE CASCADE;


--
-- Name: working_hours fk_wh_coach; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.working_hours
    ADD CONSTRAINT fk_wh_coach FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id) ON DELETE CASCADE;


--
-- Name: workout_plans fk_workout_plans_booking; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.workout_plans
    ADD CONSTRAINT fk_workout_plans_booking FOREIGN KEY (booking_id) REFERENCES public.bookings(id);


--
-- Name: workout_plans fk_workout_plans_client; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.workout_plans
    ADD CONSTRAINT fk_workout_plans_client FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id) ON DELETE CASCADE;


--
-- Name: workout_plans fk_workout_plans_coach; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.workout_plans
    ADD CONSTRAINT fk_workout_plans_coach FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id) ON DELETE CASCADE;


--
-- Name: workout_templates fk_workout_templates_coach; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.workout_templates
    ADD CONSTRAINT fk_workout_templates_coach FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id) ON DELETE CASCADE;


--
-- Name: grocery_items grocery_items_grocery_list_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.grocery_items
    ADD CONSTRAINT grocery_items_grocery_list_id_fkey FOREIGN KEY (grocery_list_id) REFERENCES public.grocery_lists(id) ON DELETE CASCADE;


--
-- Name: grocery_list_requests grocery_list_requests_client_package_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.grocery_list_requests
    ADD CONSTRAINT grocery_list_requests_client_package_id_fkey FOREIGN KEY (client_package_id) REFERENCES public.client_packages(id);


--
-- Name: grocery_list_requests grocery_list_requests_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.grocery_list_requests
    ADD CONSTRAINT grocery_list_requests_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: grocery_list_requests grocery_list_requests_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.grocery_list_requests
    ADD CONSTRAINT grocery_list_requests_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: grocery_lists grocery_lists_client_package_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.grocery_lists
    ADD CONSTRAINT grocery_lists_client_package_id_fkey FOREIGN KEY (client_package_id) REFERENCES public.client_packages(id);


--
-- Name: grocery_lists grocery_lists_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.grocery_lists
    ADD CONSTRAINT grocery_lists_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: grocery_lists grocery_lists_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.grocery_lists
    ADD CONSTRAINT grocery_lists_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: grocery_template_items grocery_template_items_grocery_template_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.grocery_template_items
    ADD CONSTRAINT grocery_template_items_grocery_template_id_fkey FOREIGN KEY (grocery_template_id) REFERENCES public.grocery_templates(id) ON DELETE CASCADE;


--
-- Name: grocery_templates grocery_templates_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.grocery_templates
    ADD CONSTRAINT grocery_templates_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id) ON DELETE CASCADE;


--
-- Name: gym_area_links gym_area_links_from_area_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_area_links
    ADD CONSTRAINT gym_area_links_from_area_id_fkey FOREIGN KEY (from_area_id) REFERENCES public.gym_areas(id) ON DELETE CASCADE;


--
-- Name: gym_area_links gym_area_links_to_area_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_area_links
    ADD CONSTRAINT gym_area_links_to_area_id_fkey FOREIGN KEY (to_area_id) REFERENCES public.gym_areas(id) ON DELETE CASCADE;


--
-- Name: gym_areas gym_areas_gym_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_areas
    ADD CONSTRAINT gym_areas_gym_id_fkey FOREIGN KEY (gym_id) REFERENCES public.gyms(id);


--
-- Name: gym_areas gym_areas_panorama_file_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_areas
    ADD CONSTRAINT gym_areas_panorama_file_id_fkey FOREIGN KEY (panorama_file_id) REFERENCES public.files(id);


--
-- Name: gym_areas gym_areas_thumbnail_file_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_areas
    ADD CONSTRAINT gym_areas_thumbnail_file_id_fkey FOREIGN KEY (thumbnail_file_id) REFERENCES public.files(id);


--
-- Name: gym_ratings gym_ratings_class_registration_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_ratings
    ADD CONSTRAINT gym_ratings_class_registration_id_fkey FOREIGN KEY (class_registration_id) REFERENCES public.class_registrations(id);


--
-- Name: gym_ratings gym_ratings_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_ratings
    ADD CONSTRAINT gym_ratings_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: gym_ratings gym_ratings_gym_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_ratings
    ADD CONSTRAINT gym_ratings_gym_id_fkey FOREIGN KEY (gym_id) REFERENCES public.gyms(id);


--
-- Name: gym_tours gym_tours_gym_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_tours
    ADD CONSTRAINT gym_tours_gym_id_fkey FOREIGN KEY (gym_id) REFERENCES public.gyms(id);


--
-- Name: gym_tours gym_tours_start_area_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gym_tours
    ADD CONSTRAINT gym_tours_start_area_id_fkey FOREIGN KEY (start_area_id) REFERENCES public.gym_areas(id) ON DELETE SET NULL;


--
-- Name: gyms gyms_cover_file_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gyms
    ADD CONSTRAINT gyms_cover_file_id_fkey FOREIGN KEY (cover_file_id) REFERENCES public.files(id);


--
-- Name: health_metric_annotations health_metric_annotations_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.health_metric_annotations
    ADD CONSTRAINT health_metric_annotations_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: health_metric_annotations health_metric_annotations_health_metric_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.health_metric_annotations
    ADD CONSTRAINT health_metric_annotations_health_metric_id_fkey FOREIGN KEY (health_metric_id) REFERENCES public.health_metrics(id);


--
-- Name: health_notes health_notes_pdf_file_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.health_notes
    ADD CONSTRAINT health_notes_pdf_file_id_fkey FOREIGN KEY (pdf_file_id) REFERENCES public.files(id);


--
-- Name: hero_slides hero_slides_image_file_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.hero_slides
    ADD CONSTRAINT hero_slides_image_file_id_fkey FOREIGN KEY (image_file_id) REFERENCES public.files(id);


--
-- Name: idempotency_keys idempotency_keys_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.idempotency_keys
    ADD CONSTRAINT idempotency_keys_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id);


--
-- Name: logged_exercises logged_exercises_workout_log_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.logged_exercises
    ADD CONSTRAINT logged_exercises_workout_log_id_fkey FOREIGN KEY (workout_log_id) REFERENCES public.workout_logs(id);


--
-- Name: loyalty_perk_redemptions loyalty_perk_redemptions_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.loyalty_perk_redemptions
    ADD CONSTRAINT loyalty_perk_redemptions_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: loyalty_perk_redemptions loyalty_perk_redemptions_loyalty_perk_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.loyalty_perk_redemptions
    ADD CONSTRAINT loyalty_perk_redemptions_loyalty_perk_id_fkey FOREIGN KEY (loyalty_perk_id) REFERENCES public.loyalty_perks(id);


--
-- Name: loyalty_perks loyalty_perks_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.loyalty_perks
    ADD CONSTRAINT loyalty_perks_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: loyalty_perks loyalty_perks_gym_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.loyalty_perks
    ADD CONSTRAINT loyalty_perks_gym_id_fkey FOREIGN KEY (gym_id) REFERENCES public.gyms(id);


--
-- Name: membership_tiers membership_tiers_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.membership_tiers
    ADD CONSTRAINT membership_tiers_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: membership_tiers membership_tiers_gym_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.membership_tiers
    ADD CONSTRAINT membership_tiers_gym_id_fkey FOREIGN KEY (gym_id) REFERENCES public.gyms(id);


--
-- Name: notifications notifications_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notifications
    ADD CONSTRAINT notifications_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id);


--
-- Name: oauth_accounts oauth_accounts_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.oauth_accounts
    ADD CONSTRAINT oauth_accounts_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: oauth_states oauth_states_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.oauth_states
    ADD CONSTRAINT oauth_states_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: package_cancellation_decisions package_cancellation_decisions_booking_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_cancellation_decisions
    ADD CONSTRAINT package_cancellation_decisions_booking_id_fkey FOREIGN KEY (booking_id) REFERENCES public.bookings(id);


--
-- Name: package_cancellation_decisions package_cancellation_decisions_client_package_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_cancellation_decisions
    ADD CONSTRAINT package_cancellation_decisions_client_package_id_fkey FOREIGN KEY (client_package_id) REFERENCES public.client_packages(id);


--
-- Name: package_cancellation_decisions package_cancellation_decisions_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_cancellation_decisions
    ADD CONSTRAINT package_cancellation_decisions_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: package_conversations package_conversations_client_package_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_conversations
    ADD CONSTRAINT package_conversations_client_package_id_fkey FOREIGN KEY (client_package_id) REFERENCES public.client_packages(id);


--
-- Name: package_conversations package_conversations_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_conversations
    ADD CONSTRAINT package_conversations_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: package_conversations package_conversations_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_conversations
    ADD CONSTRAINT package_conversations_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: package_messages package_messages_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_messages
    ADD CONSTRAINT package_messages_conversation_id_fkey FOREIGN KEY (conversation_id) REFERENCES public.package_conversations(id);


--
-- Name: package_messages package_messages_sender_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_messages
    ADD CONSTRAINT package_messages_sender_user_id_fkey FOREIGN KEY (sender_user_id) REFERENCES public.users(id);


--
-- Name: package_ratings package_ratings_client_package_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_ratings
    ADD CONSTRAINT package_ratings_client_package_id_fkey FOREIGN KEY (client_package_id) REFERENCES public.client_packages(id);


--
-- Name: package_ratings package_ratings_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_ratings
    ADD CONSTRAINT package_ratings_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: package_ratings package_ratings_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_ratings
    ADD CONSTRAINT package_ratings_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: package_visits package_visits_client_package_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_visits
    ADD CONSTRAINT package_visits_client_package_id_fkey FOREIGN KEY (client_package_id) REFERENCES public.client_packages(id);


--
-- Name: package_visits package_visits_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_visits
    ADD CONSTRAINT package_visits_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id) ON DELETE SET NULL;


--
-- Name: package_visits package_visits_completed_by_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_visits
    ADD CONSTRAINT package_visits_completed_by_user_id_fkey FOREIGN KEY (completed_by_user_id) REFERENCES public.users(id) ON DELETE SET NULL;


--
-- Name: package_visits package_visits_qr_credential_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_visits
    ADD CONSTRAINT package_visits_qr_credential_id_fkey FOREIGN KEY (qr_credential_id) REFERENCES public.qr_credentials(id) ON DELETE SET NULL;


--
-- Name: package_visits package_visits_scanned_by_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.package_visits
    ADD CONSTRAINT package_visits_scanned_by_user_id_fkey FOREIGN KEY (scanned_by_user_id) REFERENCES public.users(id) ON DELETE SET NULL;


--
-- Name: password_reset_tokens password_reset_tokens_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.password_reset_tokens
    ADD CONSTRAINT password_reset_tokens_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: payments payments_class_registration_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_class_registration_id_fkey FOREIGN KEY (class_registration_id) REFERENCES public.class_registrations(id);


--
-- Name: payments payments_client_package_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_client_package_id_fkey FOREIGN KEY (client_package_id) REFERENCES public.client_packages(id);


--
-- Name: payments payments_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: payments payments_gym_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_gym_id_fkey FOREIGN KEY (gym_id) REFERENCES public.gyms(id);


--
-- Name: penalty_appeals penalty_appeals_evidence_file_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.penalty_appeals
    ADD CONSTRAINT penalty_appeals_evidence_file_id_fkey FOREIGN KEY (evidence_file_id) REFERENCES public.files(id);


--
-- Name: penalty_appeals penalty_appeals_penalty_charge_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.penalty_appeals
    ADD CONSTRAINT penalty_appeals_penalty_charge_id_fkey FOREIGN KEY (penalty_charge_id) REFERENCES public.penalty_charges(id);


--
-- Name: penalty_appeals penalty_appeals_submitted_by_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.penalty_appeals
    ADD CONSTRAINT penalty_appeals_submitted_by_user_id_fkey FOREIGN KEY (submitted_by_user_id) REFERENCES public.users(id);


--
-- Name: penalty_charges penalty_charges_booking_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.penalty_charges
    ADD CONSTRAINT penalty_charges_booking_id_fkey FOREIGN KEY (booking_id) REFERENCES public.bookings(id);


--
-- Name: penalty_charges penalty_charges_class_registration_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.penalty_charges
    ADD CONSTRAINT penalty_charges_class_registration_id_fkey FOREIGN KEY (class_registration_id) REFERENCES public.class_registrations(id);


--
-- Name: penalty_charges penalty_charges_class_schedule_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.penalty_charges
    ADD CONSTRAINT penalty_charges_class_schedule_id_fkey FOREIGN KEY (class_schedule_id) REFERENCES public.class_schedules(id);


--
-- Name: penalty_charges penalty_charges_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.penalty_charges
    ADD CONSTRAINT penalty_charges_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: penalty_charges penalty_charges_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.penalty_charges
    ADD CONSTRAINT penalty_charges_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: penalty_charges penalty_charges_gym_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.penalty_charges
    ADD CONSTRAINT penalty_charges_gym_id_fkey FOREIGN KEY (gym_id) REFERENCES public.gyms(id);


--
-- Name: promo_code_clients promo_code_clients_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.promo_code_clients
    ADD CONSTRAINT promo_code_clients_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id) ON DELETE CASCADE;


--
-- Name: promo_code_clients promo_code_clients_promo_code_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.promo_code_clients
    ADD CONSTRAINT promo_code_clients_promo_code_id_fkey FOREIGN KEY (promo_code_id) REFERENCES public.promo_codes(id) ON DELETE CASCADE;


--
-- Name: promo_code_redemptions promo_code_redemptions_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.promo_code_redemptions
    ADD CONSTRAINT promo_code_redemptions_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: promo_code_redemptions promo_code_redemptions_promo_code_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.promo_code_redemptions
    ADD CONSTRAINT promo_code_redemptions_promo_code_id_fkey FOREIGN KEY (promo_code_id) REFERENCES public.promo_codes(id);


--
-- Name: promo_codes promo_codes_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.promo_codes
    ADD CONSTRAINT promo_codes_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: promo_codes promo_codes_gym_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.promo_codes
    ADD CONSTRAINT promo_codes_gym_id_fkey FOREIGN KEY (gym_id) REFERENCES public.gyms(id);


--
-- Name: promo_codes promo_codes_owner_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.promo_codes
    ADD CONSTRAINT promo_codes_owner_client_profile_id_fkey FOREIGN KEY (owner_client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: qr_credentials qr_credentials_auth_session_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.qr_credentials
    ADD CONSTRAINT qr_credentials_auth_session_id_fkey FOREIGN KEY (auth_session_id) REFERENCES public.auth_sessions(id) ON DELETE SET NULL;


--
-- Name: qr_credentials qr_credentials_authorized_scanner_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.qr_credentials
    ADD CONSTRAINT qr_credentials_authorized_scanner_user_id_fkey FOREIGN KEY (authorized_scanner_user_id) REFERENCES public.users(id);


--
-- Name: qr_credentials qr_credentials_booking_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.qr_credentials
    ADD CONSTRAINT qr_credentials_booking_id_fkey FOREIGN KEY (booking_id) REFERENCES public.bookings(id);


--
-- Name: qr_credentials qr_credentials_class_registration_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.qr_credentials
    ADD CONSTRAINT qr_credentials_class_registration_id_fkey FOREIGN KEY (class_registration_id) REFERENCES public.class_registrations(id);


--
-- Name: qr_credentials qr_credentials_client_membership_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.qr_credentials
    ADD CONSTRAINT qr_credentials_client_membership_id_fkey FOREIGN KEY (client_membership_id) REFERENCES public.client_memberships(id);


--
-- Name: qr_credentials qr_credentials_client_package_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.qr_credentials
    ADD CONSTRAINT qr_credentials_client_package_id_fkey FOREIGN KEY (client_package_id) REFERENCES public.client_packages(id);


--
-- Name: qr_credentials qr_credentials_rotated_from_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.qr_credentials
    ADD CONSTRAINT qr_credentials_rotated_from_id_fkey FOREIGN KEY (rotated_from_id) REFERENCES public.qr_credentials(id);


--
-- Name: qr_credentials qr_credentials_subject_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.qr_credentials
    ADD CONSTRAINT qr_credentials_subject_user_id_fkey FOREIGN KEY (subject_user_id) REFERENCES public.users(id);


--
-- Name: qr_credentials qr_credentials_used_by_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.qr_credentials
    ADD CONSTRAINT qr_credentials_used_by_user_id_fkey FOREIGN KEY (used_by_user_id) REFERENCES public.users(id);


--
-- Name: qr_scan_events qr_scan_events_qr_credential_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.qr_scan_events
    ADD CONSTRAINT qr_scan_events_qr_credential_id_fkey FOREIGN KEY (qr_credential_id) REFERENCES public.qr_credentials(id);


--
-- Name: qr_scan_events qr_scan_events_scanner_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.qr_scan_events
    ADD CONSTRAINT qr_scan_events_scanner_user_id_fkey FOREIGN KEY (scanner_user_id) REFERENCES public.users(id);


--
-- Name: reschedule_requests reschedule_requests_booking_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.reschedule_requests
    ADD CONSTRAINT reschedule_requests_booking_id_fkey FOREIGN KEY (booking_id) REFERENCES public.bookings(id);


--
-- Name: reschedule_requests reschedule_requests_proposed_slot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.reschedule_requests
    ADD CONSTRAINT reschedule_requests_proposed_slot_id_fkey FOREIGN KEY (proposed_slot_id) REFERENCES public.availability_slots(id);


--
-- Name: session_notes session_notes_booking_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.session_notes
    ADD CONSTRAINT session_notes_booking_id_fkey FOREIGN KEY (booking_id) REFERENCES public.bookings(id);


--
-- Name: session_notes session_notes_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.session_notes
    ADD CONSTRAINT session_notes_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: session_notes session_notes_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.session_notes
    ADD CONSTRAINT session_notes_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- Name: token_lot_movements token_lot_movements_lot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_lot_movements
    ADD CONSTRAINT token_lot_movements_lot_id_fkey FOREIGN KEY (lot_id) REFERENCES public.token_lots(id);


--
-- Name: token_lot_movements token_lot_movements_transaction_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_lot_movements
    ADD CONSTRAINT token_lot_movements_transaction_id_fkey FOREIGN KEY (transaction_id) REFERENCES public.token_transactions(id);


--
-- Name: token_lots token_lots_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_lots
    ADD CONSTRAINT token_lots_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: token_lots token_lots_token_purchase_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_lots
    ADD CONSTRAINT token_lots_token_purchase_id_fkey FOREIGN KEY (token_purchase_id) REFERENCES public.token_purchases(id);


--
-- Name: token_purchases token_purchases_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_purchases
    ADD CONSTRAINT token_purchases_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: token_purchases token_purchases_token_package_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_purchases
    ADD CONSTRAINT token_purchases_token_package_id_fkey FOREIGN KEY (token_package_id) REFERENCES public.token_packages(id);


--
-- Name: token_settings token_settings_updated_by_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_settings
    ADD CONSTRAINT token_settings_updated_by_fkey FOREIGN KEY (updated_by) REFERENCES public.users(id);


--
-- Name: token_transactions token_transactions_client_membership_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_transactions
    ADD CONSTRAINT token_transactions_client_membership_id_fkey FOREIGN KEY (client_membership_id) REFERENCES public.client_memberships(id);


--
-- Name: token_transactions token_transactions_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_transactions
    ADD CONSTRAINT token_transactions_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: token_transactions token_transactions_created_by_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_transactions
    ADD CONSTRAINT token_transactions_created_by_fkey FOREIGN KEY (created_by) REFERENCES public.users(id);


--
-- Name: token_transactions token_transactions_payment_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_transactions
    ADD CONSTRAINT token_transactions_payment_id_fkey FOREIGN KEY (payment_id) REFERENCES public.payments(id);


--
-- Name: token_transactions token_transactions_token_purchase_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_transactions
    ADD CONSTRAINT token_transactions_token_purchase_id_fkey FOREIGN KEY (token_purchase_id) REFERENCES public.token_purchases(id);


--
-- Name: token_wallets token_wallets_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.token_wallets
    ADD CONSTRAINT token_wallets_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: waitlist_entries waitlist_entries_availability_slot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.waitlist_entries
    ADD CONSTRAINT waitlist_entries_availability_slot_id_fkey FOREIGN KEY (availability_slot_id) REFERENCES public.availability_slots(id);


--
-- Name: waitlist_entries waitlist_entries_class_schedule_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.waitlist_entries
    ADD CONSTRAINT waitlist_entries_class_schedule_id_fkey FOREIGN KEY (class_schedule_id) REFERENCES public.class_schedules(id);


--
-- Name: waitlist_entries waitlist_entries_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.waitlist_entries
    ADD CONSTRAINT waitlist_entries_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: workout_logs workout_logs_booking_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.workout_logs
    ADD CONSTRAINT workout_logs_booking_id_fkey FOREIGN KEY (booking_id) REFERENCES public.bookings(id);


--
-- Name: workout_logs workout_logs_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.workout_logs
    ADD CONSTRAINT workout_logs_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: workout_plan_requests workout_plan_requests_booking_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.workout_plan_requests
    ADD CONSTRAINT workout_plan_requests_booking_id_fkey FOREIGN KEY (booking_id) REFERENCES public.bookings(id) ON DELETE CASCADE;


--
-- Name: workout_plan_requests workout_plan_requests_client_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.workout_plan_requests
    ADD CONSTRAINT workout_plan_requests_client_profile_id_fkey FOREIGN KEY (client_profile_id) REFERENCES public.client_profiles(id);


--
-- Name: workout_plan_requests workout_plan_requests_coach_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.workout_plan_requests
    ADD CONSTRAINT workout_plan_requests_coach_profile_id_fkey FOREIGN KEY (coach_profile_id) REFERENCES public.coach_profiles(id);


--
-- PostgreSQL database dump complete
--



--
-- phase_cf (2026-10-07): My Runs storage — appended as the migration itself.
--

SELECT pg_catalog.set_config('search_path', 'public', false);

-- phase_cf — My Runs keeps the client's runs (owner brief 2026-10-07).
--
-- Until now My Runs fetched Strava live on every view and stored nothing. The
-- owner reversed that: an imported run is FitLink's record, readable with
-- Strava disconnected, revoked or down.
--
--   runs                    one row per run, any source (STRAVA now, MANUAL
--                           later). (user_id, source, source_activity_id) is
--                           unique, so an import can only ever update.
--   fitness_webhook_events  Strava's push events, stored on receipt and
--                           processed by a job (Strava wants a 200 within 2 s).
--   fitness_connections     + last sync time and outcome; one FitLink account
--                           per Strava athlete.
--
-- Retention is configuration, not schema: see fitlink.fitness.runs.* in
-- application.properties.
--
-- Idempotent.


-- ── fitness_connections ─────────────────────────────────────────────────────
ALTER TABLE fitness_connections ADD COLUMN IF NOT EXISTS last_sync_at TIMESTAMP;
ALTER TABLE fitness_connections ADD COLUMN IF NOT EXISTS last_sync_status VARCHAR(10);
DO $$ BEGIN
    ALTER TABLE fitness_connections ADD CONSTRAINT chk_fitness_connections_sync_status
        CHECK (last_sync_status IS NULL OR last_sync_status IN ('OK', 'FAILED'));
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

-- One FitLink account per Strava athlete. Replaces the plain lookup index of
-- the same columns (webhooks resolve an athlete id to its connection).
DROP INDEX IF EXISTS idx_fitness_connections_provider_user;
CREATE UNIQUE INDEX IF NOT EXISTS uq_fitness_connections_provider_user
    ON fitness_connections (provider, provider_user_id);

-- ── runs ────────────────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS runs (
    id                          BIGSERIAL PRIMARY KEY,
    user_id                     BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    source                      VARCHAR(10) NOT NULL,
    -- The provider's id for the activity; NULL for a manual run.
    source_activity_id          VARCHAR(64),
    name                        VARCHAR(255),
    sport_type                  VARCHAR(40),
    start_time                  TIMESTAMP NOT NULL,
    distance_meters             DOUBLE PRECISION,
    moving_time_seconds         INTEGER,
    elapsed_time_seconds        INTEGER,
    average_speed_mps           DOUBLE PRECISION,
    max_speed_mps               DOUBLE PRECISION,
    total_elevation_gain_meters DOUBLE PRECISION,
    average_heartrate           DOUBLE PRECISION,
    max_heartrate               DOUBLE PRECISION,
    calories                    DOUBLE PRECISION,
    start_latitude              DOUBLE PRECISION,
    start_longitude             DOUBLE PRECISION,
    end_latitude                DOUBLE PRECISION,
    end_longitude               DOUBLE PRECISION,
    -- Google encoded polyline, as Strava sends it (map.summary_polyline).
    route_polyline              TEXT,
    description                 TEXT,
    -- Set when the source reports the activity deleted. The row is kept and
    -- hidden while fitlink.fitness.runs.keep-source-deleted is true.
    source_deleted_at           TIMESTAMP,
    created_at                  TIMESTAMP NOT NULL DEFAULT now(),
    updated_at                  TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT chk_runs_source CHECK (source IN ('STRAVA', 'MANUAL')),
    CONSTRAINT chk_runs_source_id CHECK (source = 'MANUAL' OR source_activity_id IS NOT NULL),
    CONSTRAINT chk_runs_distance CHECK (distance_meters IS NULL OR distance_meters >= 0),
    CONSTRAINT chk_runs_moving CHECK (moving_time_seconds IS NULL OR moving_time_seconds >= 0)
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_runs_user_source_activity
    ON runs (user_id, source, source_activity_id);
-- My Runs lists and totals one client's visible runs by date.
CREATE INDEX IF NOT EXISTS idx_runs_user_start
    ON runs (user_id, start_time DESC) WHERE source_deleted_at IS NULL;

-- ── fitness_webhook_events ──────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS fitness_webhook_events (
    id               BIGSERIAL PRIMARY KEY,
    provider         VARCHAR(20) NOT NULL,
    object_type      VARCHAR(20) NOT NULL,
    object_id        VARCHAR(64) NOT NULL,
    aspect_type      VARCHAR(10) NOT NULL,
    owner_id         VARCHAR(64) NOT NULL,
    -- Strava's "updates" object, as received (small JSON).
    updates          VARCHAR(1000),
    event_time       TIMESTAMP,
    received_at      TIMESTAMP NOT NULL DEFAULT now(),
    status           VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    attempts         INTEGER NOT NULL DEFAULT 0,
    processed_at     TIMESTAMP,
    last_error       VARCHAR(255),
    CONSTRAINT chk_fitness_webhook_events_provider CHECK (provider = 'STRAVA'),
    CONSTRAINT chk_fitness_webhook_events_status
        CHECK (status IN ('PENDING', 'DONE', 'IGNORED', 'FAILED'))
);
CREATE INDEX IF NOT EXISTS idx_fitness_webhook_events_pending
    ON fitness_webhook_events (received_at) WHERE status = 'PENDING';
-- Strava retries an event it thinks was missed: the same event is stored once.
CREATE UNIQUE INDEX IF NOT EXISTS uq_fitness_webhook_events_event
    ON fitness_webhook_events (provider, object_type, object_id, aspect_type, owner_id, event_time);



--
-- phase_cg (2026-10-08): My Health (WHOOP) storage — appended as the migration itself.
--

-- phase_cg — My Health: WHOOP as a health data source (owner brief 2026-10-08).
--
-- Prepared before WHOOP API access exists. The schema is provider-neutral:
-- WHOOP is the first source, the tables do not name it.
--
--   fitness_connections   + WHOOP as a provider; the client's "share My Health
--                           with my coaches" switch (OFF until they turn it on);
--                           why a reconnect is needed (EXPIRED / REVOKED); when a
--                           sync started (SYNCING) and how the last one failed.
--   health_days            one row per physiological day (a WHOOP cycle):
--                           day strain, the recovery scored for it, and the main
--                           sleep that ended it. (user, provider, cycle id) is
--                           unique, so a sync or a webhook can only update.
--   health_workouts        one row per recorded workout.
--   fitness_webhook_events + WHOOP; trace_id, which WHOOP sends to dedupe its
--                           own retries.
--
-- Disconnecting deletes the client's health rows (owner, 2026-09-26): nothing
-- here outlives the grant. The rows also go with the user (ON DELETE CASCADE).
--
-- Idempotent.


-- ── fitness_connections ─────────────────────────────────────────────────────
ALTER TABLE fitness_connections DROP CONSTRAINT IF EXISTS chk_fitness_connections_provider;
ALTER TABLE fitness_connections ADD CONSTRAINT chk_fitness_connections_provider
    CHECK (provider IN ('STRAVA', 'WHOOP'));

ALTER TABLE fitness_connections ADD COLUMN IF NOT EXISTS share_with_coaches BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE fitness_connections ADD COLUMN IF NOT EXISTS reauth_reason VARCHAR(10);
ALTER TABLE fitness_connections ADD COLUMN IF NOT EXISTS sync_started_at TIMESTAMP;
ALTER TABLE fitness_connections ADD COLUMN IF NOT EXISTS last_sync_error VARCHAR(20);
DO $$ BEGIN
    ALTER TABLE fitness_connections ADD CONSTRAINT chk_fitness_connections_reauth_reason
        CHECK (reauth_reason IS NULL OR reauth_reason IN ('EXPIRED', 'REVOKED'));
EXCEPTION WHEN duplicate_object THEN NULL; END $$;
DO $$ BEGIN
    ALTER TABLE fitness_connections ADD CONSTRAINT chk_fitness_connections_sync_error
        CHECK (last_sync_error IS NULL OR last_sync_error IN ('UNAUTHORIZED', 'RATE_LIMITED', 'UNAVAILABLE'));
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

-- ── oauth_states ────────────────────────────────────────────────────────────
-- The consent-flow state rows are per provider too.
ALTER TABLE oauth_states DROP CONSTRAINT IF EXISTS chk_oauth_states_provider;
ALTER TABLE oauth_states ADD CONSTRAINT chk_oauth_states_provider
    CHECK (provider IN ('STRAVA', 'WHOOP'));

-- ── health_days ─────────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS health_days (
    id                        BIGSERIAL PRIMARY KEY,
    user_id                   BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    provider                  VARCHAR(20) NOT NULL,
    -- The provider's id for the day (WHOOP cycle id).
    source_cycle_id           VARCHAR(64) NOT NULL,
    cycle_start               TIMESTAMP NOT NULL,
    -- NULL while the day is still going (WHOOP's current cycle).
    cycle_end                 TIMESTAMP,
    day_strain                DOUBLE PRECISION,
    average_heart_rate        INTEGER,
    max_heart_rate            INTEGER,
    kilojoules                DOUBLE PRECISION,
    recovery_score            INTEGER,
    hrv_rmssd_ms              DOUBLE PRECISION,
    resting_heart_rate        INTEGER,
    spo2_percent              DOUBLE PRECISION,
    skin_temp_celsius         DOUBLE PRECISION,
    -- The main (not nap) sleep that ended this day. Its id is what WHOOP's
    -- recovery and sleep webhooks name.
    source_sleep_id           VARCHAR(64),
    sleep_start               TIMESTAMP,
    sleep_end                 TIMESTAMP,
    -- Light + slow-wave + REM; in bed minus awake and no-data.
    sleep_duration_ms         BIGINT,
    time_in_bed_ms            BIGINT,
    sleep_performance_percent DOUBLE PRECISION,
    sleep_efficiency_percent  DOUBLE PRECISION,
    respiratory_rate          DOUBLE PRECISION,
    created_at                TIMESTAMP NOT NULL DEFAULT now(),
    updated_at                TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT chk_health_days_provider CHECK (provider IN ('WHOOP')),
    CONSTRAINT chk_health_days_recovery CHECK (recovery_score IS NULL OR recovery_score BETWEEN 0 AND 100),
    CONSTRAINT chk_health_days_strain CHECK (day_strain IS NULL OR day_strain >= 0)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_health_days_user_cycle
    ON health_days (user_id, provider, source_cycle_id);
-- My Health reads one client's latest days.
CREATE INDEX IF NOT EXISTS idx_health_days_user_start ON health_days (user_id, cycle_start DESC);
CREATE INDEX IF NOT EXISTS idx_health_days_sleep ON health_days (user_id, provider, source_sleep_id)
    WHERE source_sleep_id IS NOT NULL;

-- ── health_workouts ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS health_workouts (
    id                  BIGSERIAL PRIMARY KEY,
    user_id             BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    provider            VARCHAR(20) NOT NULL,
    source_workout_id   VARCHAR(64) NOT NULL,
    sport_name          VARCHAR(60),
    started_at          TIMESTAMP NOT NULL,
    ended_at            TIMESTAMP,
    strain              DOUBLE PRECISION,
    average_heart_rate  INTEGER,
    max_heart_rate      INTEGER,
    kilojoules          DOUBLE PRECISION,
    distance_meters     DOUBLE PRECISION,
    created_at          TIMESTAMP NOT NULL DEFAULT now(),
    updated_at          TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT chk_health_workouts_provider CHECK (provider IN ('WHOOP'))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_health_workouts_user_source
    ON health_workouts (user_id, provider, source_workout_id);
CREATE INDEX IF NOT EXISTS idx_health_workouts_user_start ON health_workouts (user_id, started_at DESC);

-- ── fitness_webhook_events ──────────────────────────────────────────────────
ALTER TABLE fitness_webhook_events DROP CONSTRAINT IF EXISTS chk_fitness_webhook_events_provider;
ALTER TABLE fitness_webhook_events ADD CONSTRAINT chk_fitness_webhook_events_provider
    CHECK (provider IN ('STRAVA', 'WHOOP'));
ALTER TABLE fitness_webhook_events ADD COLUMN IF NOT EXISTS trace_id VARCHAR(100);
-- WHOOP retries a delivery up to five times; each carries the same trace_id.
CREATE UNIQUE INDEX IF NOT EXISTS uq_fitness_webhook_events_trace
    ON fitness_webhook_events (provider, trace_id) WHERE trace_id IS NOT NULL;

