import { useParams } from 'react-router';
import {
  useDeleteSellerProductMutation, useGetSellerChoicesQuery, useGetSellerProductQuery, useSaveSellerProductMutation,
} from '../../api/sellerApi';
import { ProductForm } from '../admin/ProductFormPage';

/** A marketplace seller adding or changing one of their own products (in the seller panel). */
export default function SellerProductFormPage() {
  const { id } = useParams();
  const query = useGetSellerProductQuery(id, { skip: !id });
  const { data: departments = [] } = useGetSellerChoicesQuery('departments');
  const { data: categories = [] } = useGetSellerChoicesQuery('categories');
  const { data: brands = [] } = useGetSellerChoicesQuery('brands');
  const saving = useSaveSellerProductMutation();
  const deleting = useDeleteSellerProductMutation();
  return (
    <ProductForm id={id} query={query} choices={{ departments, categories, brands }} saving={saving} deleting={deleting}
      base="/seller/products" backLabel="All products" seller
      choicesNote="Missing a department or category? Ask the store to add it. A new brand: just type its name." />
  );
}
