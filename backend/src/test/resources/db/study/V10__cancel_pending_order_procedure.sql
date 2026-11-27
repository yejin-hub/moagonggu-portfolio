-- STUDY/TEST ONLY. Not in db/migration, so application Flyway will NOT install this.
CREATE SCHEMA IF NOT EXISTS moagonggu_study;
REVOKE ALL ON SCHEMA moagonggu_study FROM PUBLIC;
CREATE OR REPLACE PROCEDURE moagonggu_study.cancel_pending_order(
    IN p_order_id UUID, IN p_actor_id UUID, IN p_reason TEXT
)
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = pg_catalog, public
AS $$
DECLARE current_status TEXT; owner_id UUID; line RECORD;
BEGIN
    IF p_reason IS NULL OR length(btrim(p_reason)) NOT BETWEEN 1 AND 500 THEN
        RAISE EXCEPTION 'Invalid cancellation reason' USING ERRCODE='22023';
    END IF;
    SELECT o.status,g.leader_id INTO current_status,owner_id
    FROM public.orders o JOIN public.group_buys g ON g.id=o.group_buy_id
    WHERE o.id=p_order_id FOR UPDATE OF o;
    IF NOT FOUND THEN RAISE EXCEPTION 'Order unavailable' USING ERRCODE='P0002'; END IF;
    IF p_actor_id IS NULL OR owner_id<>p_actor_id THEN
        RAISE EXCEPTION 'Not the group leader' USING ERRCODE='42501';
    END IF;
    IF current_status='CANCELLED' THEN RETURN; END IF;
    IF current_status<>'PENDING' THEN RAISE EXCEPTION 'Only pending orders can be cancelled' USING ERRCODE='55000'; END IF;
    FOR line IN
        SELECT p.id,p.reserved_quantity,i.quantity
        FROM public.order_items i JOIN public.products p ON p.id=i.product_id
        WHERE i.order_id=p_order_id ORDER BY p.id FOR UPDATE OF p
    LOOP
        IF line.reserved_quantity<line.quantity THEN
            RAISE EXCEPTION 'Reservation invariant failed' USING ERRCODE='23514';
        END IF;
        UPDATE public.products SET reserved_quantity=reserved_quantity-line.quantity,updated_at=clock_timestamp() WHERE id=line.id;
    END LOOP;
    UPDATE public.orders SET status='CANCELLED',cancellation_reason=btrim(p_reason),cancelled_at=clock_timestamp(),updated_at=clock_timestamp()
    WHERE id=p_order_id;
    -- No COMMIT/ROLLBACK: the caller owns the transaction boundary.
END $$;
REVOKE ALL ON PROCEDURE moagonggu_study.cancel_pending_order(UUID,UUID,TEXT) FROM PUBLIC;
