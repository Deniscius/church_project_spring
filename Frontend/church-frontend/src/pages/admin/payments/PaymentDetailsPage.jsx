import React from 'react';
import { Navigate, useParams } from 'react-router-dom';
import { ROUTES } from '../../../constants/routes';

/** Anciens liens : le paiement se lit maintenant sur la demande elle-même. */
export default function PaymentDetailsPage() {
  const { id } = useParams();
  return <Navigate to={`${ROUTES.REQUESTS}/${id}`} state={{ from: ROUTES.PAYMENTS }} replace />;
}
